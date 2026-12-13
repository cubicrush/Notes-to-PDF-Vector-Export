use std::{fs,io::{Read,Write},path::Path};
use lopdf::{Document, Object, dictionary};

const LIMIT:u64=384*1024*1024;
fn err(e:impl std::fmt::Display)->String{e.to_string()}
fn atomic_write(path:&Path,bytes:&[u8])->Result<(),String>{
    let mut temp_name=path.as_os_str().to_os_string();temp_name.push(".tmp");let temp=std::path::PathBuf::from(temp_name);
    let mut file=fs::File::create(&temp).map_err(err)?;
    file.write_all(bytes).map_err(err)?;file.sync_all().map_err(err)?;drop(file);
    fs::rename(&temp,path).map_err(err)
}
// Private immutable staging input; versioned deterministic fingerprint protects
// against accidentally reusing another note's pages or a changed page selection.
fn fingerprint(input:&Path,indices:&[usize])->Result<String,String>{
    let mut file=fs::File::open(input).map_err(err)?;
    let mut hash=0xcbf29ce484222325u64;let mut buf=[0u8;65536];
    loop{let n=file.read(&mut buf).map_err(err)?;if n==0{break;}
        for b in &buf[..n]{hash^=*b as u64;hash=hash.wrapping_mul(0x100000001b3);}
    }
    Ok(format!("checkpoint-v1:{hash:016x}:{indices:?}"))
}
fn valid_page(path:&Path)->bool{
    fs::metadata(path).is_ok_and(|m|m.len()>8&&m.len()<=LIMIT)&&
        Document::load(path).is_ok_and(|d|d.get_pages().len()==1)
}
// Graft each generated one-page document's entire Pages tree beneath a new
// root, preserving inherited attributes and all page resources. No rasterization.
fn merge(paths:&[std::path::PathBuf],output:&Path)->Result<(),String>{
    if paths.is_empty(){return Err("No pages".into());}
    let mut out=Document::with_version("1.7");
    let root=out.new_object_id();let mut kids=Vec::new();let mut next=out.max_id+1;
    for path in paths{
        let mut src=Document::load(path).map_err(err)?;
        if src.get_pages().len()!=1{return Err("Invalid checkpoint page".into());}
        src.renumber_objects_with(next);
        let cat=src.trailer.get(b"Root").and_then(Object::as_reference).map_err(err)?;
        let pages=src.get_dictionary(cat).and_then(|d|d.get(b"Pages")).and_then(Object::as_reference).map_err(err)?;
        src.get_object_mut(pages).and_then(Object::as_dict_mut).map_err(err)?.set("Parent",root);
        kids.push(Object::Reference(pages));next=src.max_id+1;
        out.objects.extend(src.objects);
        out.max_id=next-1;
    }
    out.objects.insert(root,Object::Dictionary(dictionary!{"Type"=>"Pages","Kids"=>Object::Array(kids),"Count"=>paths.len() as i64}));
    let catalog=out.add_object(dictionary!{"Type"=>"Catalog","Pages"=>root});
    out.trailer.set("Root",catalog);
    out.prune_objects();
    out.compress();
    let mut bytes=Vec::new();out.save_to(&mut bytes).map_err(err)?;
    if bytes.len() as u64>LIMIT{return Err("Output too large".into());}
    atomic_write(output,&bytes)
}
pub fn convert_checkpointed(input:&Path,output:&Path,selection:&str,dir:&Path,mut progress:impl FnMut(usize,usize)->bool)->Result<usize,String>{
    let len=fs::metadata(input).map_err(err)?.len();
    if len==0||len>256*1024*1024{return Err("Invalid input size".into());}
    let parsed=sdocx::parse_detailed(input).map_err(err)?;
    let doc=parsed.document;let layout=sdocx::layout_document(&doc);
    let indices=if selection.trim().is_empty(){(0..layout.pages.len()).collect::<Vec<_>>()}
        else{sdocx::parse_page_selection(selection,layout.pages.len()).map_err(err)?};
    if indices.is_empty()||indices.len()>2000{return Err("Invalid page count".into());}
    fs::create_dir_all(dir).map_err(err)?;
    let marker=dir.join("manifest");let expected=fingerprint(input,&indices)?;
    if fs::read_to_string(&marker).ok().as_deref()!=Some(expected.as_str()){
        for entry in fs::read_dir(dir).map_err(err)?{let entry=entry.map_err(err)?;if entry.file_type().map_err(err)?.is_file(){fs::remove_file(entry.path()).map_err(err)?;}}
        atomic_write(&marker,expected.as_bytes())?;
    }
    let fonts=sdocx::fonts::FontBook::default();let options=sdocx::PdfOptions::from_font_book(&fonts);
    let mut cache=sdocx::DocumentTextCache::default();
    let mut paths=Vec::new();let mut size=0u64;let total=indices.len();
    for (i,&index) in indices.iter().enumerate(){
        if !progress(i,total){return Err("Paused".into());}
        let path=dir.join(format!("page-{i:05}.pdf"));
        if !valid_page(&path){
            let rendered=sdocx::render_layout_pages_pdf_detailed_with_cache(&doc,&layout,&[index],&sdocx::RenderOptions::default(),&options,&fonts,&mut cache).map_err(err)?;
            if rendered.bytes.len() as u64>LIMIT-size{return Err("Checkpoint size limit".into());}
            atomic_write(&path,&rendered.bytes)?;
        }
        size=size.checked_add(fs::metadata(&path).map_err(err)?.len()).ok_or("Size overflow")?;
        if size>LIMIT{return Err("Checkpoint size limit".into());}
        paths.push(path);
    }
    if !progress(total,total){return Err("Paused".into());}
    if paths.len()==1{atomic_write(output,&fs::read(&paths[0]).map_err(err)?)?;}else{merge(&paths,output)?;}
    Ok(total)
}
#[cfg(test)]
mod tests{
    use super::*;
    #[test]fn checkpoint_survives_pause_and_reuses_page(){
        let input=Path::new(env!("CARGO_MANIFEST_DIR")).join("../sdocx/tests/fixtures/native_body_table.sdocx");
        let dir=std::env::temp_dir().join(format!("checkpoint-test-{}",std::process::id()));
        let _=fs::remove_dir_all(&dir);fs::create_dir_all(&dir).unwrap();
        let pages=dir.join("pages");let output=dir.join("result.pdf");
        assert!(convert_checkpointed(&input,&output,"1",&pages,|done,_|done==0).is_err());
        let page=pages.join("page-00000.pdf");assert!(valid_page(&page));assert!(!output.exists());
        let before=fs::read(&page).unwrap();assert_eq!(convert_checkpointed(&input,&output,"1",&pages,|_,_|true).unwrap(),1);
        assert_eq!(fs::read(&page).unwrap(),before);assert_eq!(fs::read(&output).unwrap(),before);
        // Exercise the vector page tree merger with two separate PDF sources.
        let second=dir.join("second.pdf");fs::copy(&page,&second).unwrap();
        merge(&[page,second],&output).unwrap();
        assert_eq!(Document::load(&output).unwrap().get_pages().len(),2);
        let _=fs::remove_dir_all(dir);
    }
}

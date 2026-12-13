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
    Ok(format!("checkpoint-v2:{hash:016x}:{indices:?}"))
}
fn valid_page(path:&Path)->bool{
    fs::metadata(path).is_ok_and(|m|m.len()>8&&m.len()<=LIMIT)&&
        Document::load(path).is_ok_and(|d|d.get_pages().len()==1)
}
// Match the existing WebView native fallback's physical page size. These
// are generated one-page PDFs, never arbitrary imported PDFs. Wrap rather
// than rasterize the content, preserving the original drawing operators.
fn samsung_geometry(bytes:&[u8])->Result<Vec<u8>,String>{
    let mut doc=Document::load_mem(bytes).map_err(err)?;
    let pages=doc.get_pages();
    if pages.len()!=1{return Err("Expected one generated page".into());}
    let id=pages[&1];
    let bounds=doc.get_dictionary(id).and_then(|d|d.get(b"MediaBox")).and_then(Object::as_array).map_err(err)?;
    if bounds.len()!=4{return Err("Invalid media box".into());}
    let x=bounds[0].as_float().map_err(err)?;let y=bounds[1].as_float().map_err(err)?;
    let w=bounds[2].as_float().map_err(err)?;let h=bounds[3].as_float().map_err(err)?;
    if x!=0.0||y!=0.0||!w.is_finite()||!h.is_finite()||w<=0.0||h<=0.0{return Err("Unsupported generated page geometry".into());}
    if doc.get_dictionary(id).map_err(err)?.has(b"Annots"){return Err("Cannot safely transform annotated page".into());}
    let scale=(600.0/w).min(14400.0/h);let width=w*scale;let height=(h*scale).floor().max(1.0);let dy=height-h*scale;
    let original=doc.get_page_content(id).map_err(err)?;
    let mut content=format!("q\n{scale:.9} 0 0 {scale:.9} 0 {dy:.9} cm\n").into_bytes();
    content.extend_from_slice(&original);content.extend_from_slice(b"\nQ\n");
    let stream=doc.add_object(lopdf::Stream::new(lopdf::Dictionary::new(),content));
    let rect=Object::Array(vec![0.into(),0.into(),width.into(),height.into()]);
    let page=doc.get_object_mut(id).and_then(Object::as_dict_mut).map_err(err)?;
    page.set("Contents",stream);page.set("MediaBox",rect.clone());page.set("CropBox",rect);
    doc.prune_objects();doc.compress();
    let mut out=Vec::new();doc.save_to(&mut out).map_err(err)?;Ok(out)
}
// Only byte-identical leaf streams with no indirect dictionary references
// qualify. Do not deduplicate page dictionaries, annotations or content streams.
fn deduplicate_resources(doc:&mut Document)->usize{
    use std::{collections::HashMap,hash::{Hash,Hasher}};
    use lopdf::ObjectId;
    fn has_ref(o:&Object)->bool{
        match o{
            Object::Reference(_)=>true,
            Object::Array(a)=>a.iter().any(has_ref),
            Object::Dictionary(d)=>d.iter().any(|(_,v)|has_ref(v)),
            Object::Stream(_)=>true,
            _=>false
        }
    }
    fn rewrite(o:&mut Object,aliases:&HashMap<ObjectId,ObjectId>){
        match o{
            Object::Reference(id)=>{if let Some(target)=aliases.get(id){*id=*target;}},
            Object::Array(a)=>for v in a{rewrite(v,aliases);},
            Object::Dictionary(d)=>for (_,v) in d.iter_mut(){rewrite(v,aliases);},
            Object::Stream(s)=>for (_,v) in s.dict.iter_mut(){rewrite(v,aliases);},
            _=>{}
        }
    }
    let mut keys:HashMap<u64,Vec<ObjectId>>=HashMap::new();
    let mut aliases=HashMap::new();
    for (&id,obj) in &doc.objects{
        let Object::Stream(s)=obj else{continue};
        if !s.dict.get(b"Subtype").is_ok_and(|v|v.as_name().is_ok_and(|n|n==b"Image"))&&!s.dict.has(b"Length1"){continue;}
        if s.dict.iter().any(|(_,v)|has_ref(v)){continue;}
        let mut h=std::collections::hash_map::DefaultHasher::new();
        format!("{:?}",s.dict).hash(&mut h);s.content.hash(&mut h);
        let candidates=keys.entry(h.finish()).or_default();
        let same=candidates.iter().find(|other| match doc.objects.get(other){
            Some(Object::Stream(t))=>s.content==t.content&&format!("{:?}",s.dict)==format!("{:?}",t.dict),
            _=>false
        });
        if let Some(&other)=same{aliases.insert(id,other);}else{candidates.push(id);}
    }
    for obj in doc.objects.values_mut(){rewrite(obj,&aliases);}
    for id in aliases.keys(){doc.objects.remove(id);}
    aliases.len()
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
    deduplicate_resources(&mut out);
    out.compress();
    // Stream the final PDF to disk instead of allocating a second full PDF buffer.
    let mut temp_name=output.as_os_str().to_os_string();temp_name.push(".tmp");let temp=std::path::PathBuf::from(temp_name);
    let mut file=fs::File::create(&temp).map_err(err)?;
    let result=(||{out.save_to(&mut file).map_err(err)?;file.sync_all().map_err(err)?;
        if file.metadata().map_err(err)?.len()>LIMIT{return Err("Output too large".into());}Ok(())})();
    drop(file);
    if result.is_err(){let _=fs::remove_file(&temp);return result;}
    fs::rename(&temp,output).map_err(err)
}
pub fn convert_checkpointed(input:&Path,output:&Path,selection:&str,dir:&Path,progress:impl FnMut(usize,usize)->bool)->Result<usize,String>{
    convert_checkpointed_workers(input,output,selection,dir,1,progress)
}
pub fn convert_checkpointed_workers(input:&Path,output:&Path,selection:&str,dir:&Path,workers:usize,mut progress:impl FnMut(usize,usize)->bool)->Result<usize,String>{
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
    let total=indices.len();
    let paths:Vec<_>=(0..total).map(|i|dir.join(format!("page-{i:05}.pdf"))).collect();
    let mut size=0u64;
    let parallel=workers>=2&&total>=4&&len<=8*1024*1024;
    // Keep JNI callbacks on the caller thread. The optional helper owns its
    // own document/font/cache; it never shares mutable renderer state.
    std::thread::scope(|scope|->Result<(),String>{
        type Job=(usize,std::path::PathBuf);
        let (tx,rx)=std::sync::mpsc::channel::<Job>();
        let (answers,results)=std::sync::mpsc::channel::<Result<(),String>>();
        let helper=if parallel{Some(scope.spawn(move||{
            let init=(||->Result<_,String>{
                let doc=sdocx::parse_detailed(input).map_err(err)?.document;
                let layout=sdocx::layout_document(&doc);
                Ok((doc,layout))
            })();
            let fonts=sdocx::fonts::FontBook::default();let options=sdocx::PdfOptions::from_font_book(&fonts);
            let mut cache=sdocx::DocumentTextCache::default();
            for (index,path) in rx{
                let result=match &init{
                    Ok((doc,layout))=>sdocx::render_layout_pages_pdf_detailed_with_cache(doc,layout,&[index],&sdocx::RenderOptions::default(),&options,&fonts,&mut cache)
                        .map_err(err).and_then(|r|if r.bytes.len() as u64<=LIMIT{samsung_geometry(&r.bytes).and_then(|b|if b.len() as u64<=LIMIT{atomic_write(&path,&b)}else{Err("Page too large".into())})}else{Err("Page too large".into())}),
                    Err(e)=>Err(e.clone())
                };
                if answers.send(result).is_err(){break;}
            }
        }))}else{drop(rx);drop(answers);None};
        let work=(||->Result<(),String>{
            let mut i=0;
            while i<total{
                if !progress(i,total){return Err("Paused".into());}
                let pair=parallel&&i+1<total;
                let second=pair&&!valid_page(&paths[i+1]);
                if second{tx.send((indices[i+1],paths[i+1].clone())).map_err(err)?;}
                if !valid_page(&paths[i]){
                    let rendered=sdocx::render_layout_pages_pdf_detailed_with_cache(&doc,&layout,&[indices[i]],&sdocx::RenderOptions::default(),&options,&fonts,&mut cache).map_err(err)?;
                    if rendered.bytes.len() as u64>LIMIT-size{return Err("Checkpoint size limit".into());}
                    let normalized=samsung_geometry(&rendered.bytes)?;
                    if normalized.len() as u64>LIMIT-size{return Err("Checkpoint size limit".into());}
                    atomic_write(&paths[i],&normalized)?;
                }
                if second{results.recv().map_err(err)??;}
                let end=if pair{i+2}else{i+1};
                for path in &paths[i..end]{
                    size=size.checked_add(fs::metadata(path).map_err(err)?.len()).ok_or("Size overflow")?;
                    if size>LIMIT{return Err("Checkpoint size limit".into());}
                }
                i=end;
            }
            Ok(())
        })();
        drop(tx);
        if let Some(h)=helper{h.join().map_err(|_|"Parallel renderer panicked".to_string())?;}
        work
    })?;
    if !progress(total,total){return Err("Paused".into());}
    if paths.len()==1{atomic_write(output,&fs::read(&paths[0]).map_err(err)?)?;}else{merge(&paths,output)?;}
    Ok(total)
}
#[cfg(test)]
mod tests{
    use super::*;
    #[test]fn samsung_geometry_preserves_vectors_and_page_aspect(){
        let source=sdocx::RenderedPage::new(0,400,201,r#"<svg xmlns="http://www.w3.org/2000/svg" width="400" height="201"><path d="M5 5 L100 50" stroke="red"/></svg>"#.into());
        let raw=sdocx::render_svg_pages_pdf(&[source],&sdocx::PdfOptions::default()).unwrap();
        let normalized=samsung_geometry(&raw).unwrap();
        let pdf=Document::load_mem(&normalized).unwrap();let id=pdf.get_pages()[&1];
        let bounds=pdf.get_dictionary(id).unwrap().get(b"MediaBox").unwrap().as_array().unwrap();
        assert!((bounds[2].as_float().unwrap()-600.0).abs()<0.01);
        assert_eq!(bounds[3].as_float().unwrap(),301.0);
        let operations=lopdf::content::Content::decode(&pdf.get_page_content(id).unwrap()).unwrap().operations;
        assert!(operations.iter().any(|op|op.operator=="cm"));
        assert!(operations.iter().any(|op|op.operator=="S"));
        assert!(!pdf.objects.values().any(|o|o.as_stream().is_ok_and(|s|s.dict.get(b"Subtype").is_ok_and(|v|v.as_name().is_ok_and(|n|n==b"Image")))));
    }
    #[test]fn exact_leaf_stream_deduplication_preserves_references(){
        use lopdf::Stream;
        let mut d=Document::with_version("1.7");
        let a=d.add_object(Stream::new(dictionary!{"Subtype"=>"Image","Width"=>1,"Height"=>1},vec![1,2,3]));
        let b=d.add_object(Stream::new(dictionary!{"Subtype"=>"Image","Width"=>1,"Height"=>1},vec![1,2,3]));
        let c=d.add_object(Stream::new(dictionary!{"Subtype"=>"Image","Width"=>2,"Height"=>1},vec![1,2,3]));
        let arr=d.add_object(Object::Array(vec![a.into(),b.into(),c.into()]));
        assert_eq!(deduplicate_resources(&mut d),1);
        assert!(d.objects.contains_key(&c));
        let v=d.get_object(arr).unwrap().as_array().unwrap();
        assert_eq!(v[0],v[1]);assert_ne!(v[0],v[2]);
    }
    #[test]fn parallel_four_page_resume_matches_serial_dimensions_and_contents(){
        // Real parser input, synthetic non-private note. Four distinct page sizes
        // exercise ordered output as well as the actual two-worker path.
        use std::io::Cursor;
        let dir=std::env::temp_dir().join(format!("checkpoint-parallel-{}",std::process::id()));
        let _=fs::remove_dir_all(&dir);fs::create_dir_all(&dir).unwrap();
        let mut zip=zip::ZipWriter::new(Cursor::new(Vec::new()));
        for i in 0..4u32{
            let mut page=vec![0;8];page.extend_from_slice(&[1,0,5]);
            page.extend_from_slice(&0u32.to_le_bytes());page.push(0);
            for v in [0u32,1080+i*100,1527+i*50,0,0]{page.extend_from_slice(&v.to_le_bytes());}
            let name=format!("page{i}");page.extend_from_slice(&(name.len() as u16).to_le_bytes());
            for c in name.encode_utf16(){page.extend_from_slice(&c.to_le_bytes());}
            page.extend_from_slice(&0i64.to_le_bytes());page.extend_from_slice(&5500u32.to_le_bytes());page.extend_from_slice(&4000u32.to_le_bytes());
            let offset=page.len() as u32;page[..4].copy_from_slice(&offset.to_le_bytes());page[4..8].copy_from_slice(&offset.to_le_bytes());
            page.extend_from_slice(&1u16.to_le_bytes());page.extend_from_slice(&0u16.to_le_bytes());
            page.extend_from_slice(&20u32.to_le_bytes());page.extend_from_slice(&0u32.to_le_bytes());page.extend_from_slice(&[2,2,0,3,0,0,0]);
            page.extend_from_slice(&0u32.to_le_bytes());page.push(0);page.extend_from_slice(&0u32.to_le_bytes());
            page.extend_from_slice(&[0xbb;32]);page.extend_from_slice(&[0xcc;32]);page.extend_from_slice(b"Page for SAMSUNG S-Pen SDK");
            zip.start_file(format!("page{i}.page"),zip::write::SimpleFileOptions::default()).unwrap();zip.write_all(&page).unwrap();
        }
        let input=dir.join("four.sdocx");fs::write(&input,zip.finish().unwrap().into_inner()).unwrap();
        let serial=dir.join("serial.pdf");let parallel=dir.join("parallel.pdf");let checkpoints=dir.join("parallel-pages");
        assert_eq!(convert_checkpointed_workers(&input,&serial,"",&dir.join("serial-pages"),1,|_,_|true).unwrap(),4);
        let mut observed=Vec::new();
        assert!(convert_checkpointed_workers(&input,&parallel,"",&checkpoints,2,|done,total|{observed.push((done,total));done<2}).is_err());
        assert_eq!(observed,vec![(0,4),(2,4)]);
        assert!(valid_page(&checkpoints.join("page-00000.pdf")));assert!(valid_page(&checkpoints.join("page-00001.pdf")));assert!(!parallel.exists());
        let before=fs::read(checkpoints.join("page-00000.pdf")).unwrap();
        assert_eq!(convert_checkpointed_workers(&input,&parallel,"",&checkpoints,2,|_,_|true).unwrap(),4);
        assert_eq!(fs::read(checkpoints.join("page-00000.pdf")).unwrap(),before);
        let a=Document::load(serial).unwrap();let b=Document::load(parallel).unwrap();
        for (i,id) in a.get_pages(){
            let other=b.get_pages()[&i];
            assert_eq!(a.get_dictionary(id).unwrap().get(b"MediaBox").unwrap(),b.get_dictionary(other).unwrap().get(b"MediaBox").unwrap());
            assert_eq!(a.get_page_content(id).unwrap(),b.get_page_content(other).unwrap());
        }
        let _=fs::remove_dir_all(dir);
    }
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

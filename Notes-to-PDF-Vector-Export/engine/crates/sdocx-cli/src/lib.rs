//! File-based bridge for the native renderer. Android's JNI shim passes only
//! app-private temporary paths; no JavaScript or Android dependency in Rust.
use std::{ffi::{CStr,c_char}, path::Path, fs, panic::{catch_unwind, AssertUnwindSafe}};

pub fn convert_file(input: &Path, output: &Path, selection: &str) -> Result<usize,String> {
    let len = fs::metadata(input).map_err(|e|e.to_string())?.len();
    if len == 0 || len > 256*1024*1024 { return Err("Invalid input size".into()); }
    let parsed = sdocx::parse_detailed(input).map_err(|e|e.to_string())?;
    let doc = parsed.document;
    let layout = sdocx::layout_document(&doc);
    let indices = if selection.trim().is_empty() {
        (0..layout.pages.len()).collect::<Vec<_>>()
    } else {
        sdocx::parse_page_selection(selection,layout.pages.len()).map_err(|e|e.to_string())?
    };
    if indices.is_empty() || indices.len()>2000 { return Err("Invalid page count".into()); }
    let fonts = sdocx::fonts::FontBook::default();
    let options = sdocx::PdfOptions::from_font_book(&fonts);
    let result = sdocx::render_layout_pages_pdf_detailed_with_fonts(
        &doc,&layout,&indices,&sdocx::RenderOptions::default(),&options,&fonts
    ).map_err(|e|e.to_string())?;
    if !result.bytes.starts_with(b"%PDF-") { return Err("Invalid PDF output".into()); }
    fs::write(output,&result.bytes).map_err(|e|e.to_string())?;
    Ok(indices.len())
}

/// Returns positive page count or a negative error status.
/// # Safety
/// All arguments must be valid NUL-terminated UTF-8 strings for the duration
/// of the call; input and output must be distinct app-controlled files.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn notes_render_pdf(input:*const c_char,output:*const c_char,selection:*const c_char)->i32 {
    if input.is_null() || output.is_null() || selection.is_null() { return -1; }
    match catch_unwind(AssertUnwindSafe(|| {
        let input=unsafe{CStr::from_ptr(input)}.to_str().map_err(|_|())?;
        let output=unsafe{CStr::from_ptr(output)}.to_str().map_err(|_|())?;
        let selection=unsafe{CStr::from_ptr(selection)}.to_str().map_err(|_|())?;
        if input==output || selection.len()>5000 { return Err(()); }
        convert_file(Path::new(input),Path::new(output),selection).map_err(|_|())
    })) {
        Ok(Ok(n))=>n as i32, Ok(Err(()))=>-2, Err(_)=>-3
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn native_bridge_exports_real_fixture_and_rejects_bad_selection() {
        let fixture=Path::new(env!("CARGO_MANIFEST_DIR")).join("../sdocx/tests/fixtures/native_body_table.sdocx");
        let target=std::env::temp_dir().join(format!("notes-native-{}.pdf",std::process::id()));
        let pages=convert_file(&fixture,&target,"1").expect("native fixture export");
        assert_eq!(pages,1);assert!(fs::read(&target).unwrap().starts_with(b"%PDF-"));
        assert!(convert_file(&fixture,&target,"99999").is_err());
        let _=fs::remove_file(target);
    }
}

mod checkpoint;
pub use checkpoint::{convert_checkpointed,convert_checkpointed_workers};
type ProgressCallback = unsafe extern "C" fn(*mut std::ffi::c_void,i32,i32)->i32;
/// # Safety
/// All strings and the callback context are valid until this function returns.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn notes_render_checkpointed(input:*const c_char,output:*const c_char,selection:*const c_char,dir:*const c_char,workers:i32,ctx:*mut std::ffi::c_void,callback:ProgressCallback)->i32{
    if input.is_null()||output.is_null()||selection.is_null()||dir.is_null(){return -1;}
    match catch_unwind(AssertUnwindSafe(||{
        let input=unsafe{CStr::from_ptr(input)}.to_str().map_err(|_|())?;
        let output=unsafe{CStr::from_ptr(output)}.to_str().map_err(|_|())?;
        let selection=unsafe{CStr::from_ptr(selection)}.to_str().map_err(|_|())?;
        let dir=unsafe{CStr::from_ptr(dir)}.to_str().map_err(|_|())?;
        if input==output||selection.len()>5000{return Err(());}
        convert_checkpointed_workers(Path::new(input),Path::new(output),selection,Path::new(dir),workers.clamp(1,2) as usize,|done,total|{
            (unsafe{callback(ctx,done as i32,total as i32)})!=0
        }).map_err(|_|())
    })){Ok(Ok(n))=>n as i32,Ok(Err(()))=>-2,Err(_)=>-3}
}

# Selected feature development
Development branch only; test ads and separate debug package. No production release.

Implemented first pass:
- Final-output page ranges (1-based; original order; validation after conversion). Not secure redaction. Links to omitted pages, forms and imported outline preservation need dedicated tests.
- Existing PDF merge in system picker order with confirmation, up to 30 sources; vector page copying, not note ad bypass. Encrypted PDFs unsupported; complex annotations/forms may not survive copying.
- Native page-by-page PDF preview; page bookmarks for vector output/merge, not raster output. Generic page labels, not semantic heading recognition.
- Recognized handwriting as TXT, Markdown and minimal DOCX; not typeset formula recovery. Explicit opt-in local text index, up to 100 entries and 2M characters total; clear via search dialog.
- Cooperative cancel and phase-level estimated remaining time; synchronous WASM render cannot be interrupted mid-call. Not a foreground service.
- English/Hungarian primary controls; remaining dialogs need translation.
Pending: continuous note fixtures and segmentation, foreground-service lifecycle, semantic TOC, more pen/object parity, chemical and diagram recognition. No claim of completion for these.

Second pass: continuous/unknown page-mode native rendering path and fallback for recognized composition geometry limitations. Preserves native renderer output, scales long pages within PDF limits, reports fidelity caveats. A foreground data-sync service keeps the process prioritized and shows progress/cancel while the Activity is alive; it does not migrate WebView work out of the Activity and cannot recover after process death. Test Home/screen-off and Android 13+ notification permission on hardware. No production release.

Third pass: experimental offline drawing tools for an explicitly selected source page after vector unlock. Linear plot CSV uses a detected lower-left axis pair plus user-entered numerical calibration. The MOL prototype converts only isolated unlabeled single-bond carbon skeletons to a candidate V2000 graph, rejecting some ambiguous geometry; never claims general chemical OCR, bond orders or stereochemistry. User sees a candidate preview before export. Synthetic unit tests added.

Fourth pass: opt-in manual chapter names in the PDF outline (original output page references; no extra printed TOC page), direct page jump in preview, logarithmic X/Y axis calibration and optional manual page-percent axis bounds, expanded Hungarian primary UI and progress translation, accent-insensitive search with original excerpts/page numbers, duplicate index prevention and Word page headings. Added regression tests. Existing index format remains readable. Device validation and exact Samsung rendering parity are still outstanding.

Fifth pass: PDF outlines support manual #/##/### nesting, document groups in merged files and optional numbered-heading candidates from recognized first lines (requires handwriting recognition, no semantic AI or printed TOC). Optional conservative double/triple bond recognition matches isolated shorter parallel strokes to a primary skeletal segment; carbon valence is checked using bond order. This remains an experimental candidate, not general chemical OCR. Diagnostic page labels now refer to exported page numbers. CI retries only recognizable transient network failures, never masks compile/test errors.

Sixth pass: separate scatter plot mode exports isolated small stroke centroids (rejects boundary ticks and extended curves). MOL candidates have numbered graphical previews and explicit manual neutral-element correction with bond-order validation; this is NOT automated heteroatom OCR. Existing candidate bonds are preserved. Added targeted regression tests.

Seventh pass: edit existing PDFs with explicit page order, deletion by omission, duplication and clockwise rotation; original files unchanged, complex form/outline preservation not guaranteed. Local numerical analysis of candidate chart CSV: linear fit, RMSE/R², exponential fit in log-space, trapezoidal integral, input validation. Extractive study overview and explicit definition-pair Anki TSV export from recognized text; no AI claims. New regression tests and conservative PDF save settings.
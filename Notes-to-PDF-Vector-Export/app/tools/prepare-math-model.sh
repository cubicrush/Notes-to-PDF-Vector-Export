#!/usr/bin/env bash
set -euo pipefail
MODEL="onnx-community/TexTeller3-ONNX"
REV="ed90c61"
BASE="https://huggingface.co/$MODEL/resolve/$REV"
DEST="$1"
mkdir -p "$DEST/models/$MODEL/onnx"
npm install --no-save --no-audit --no-fund @huggingface/transformers@3.8.1
for f in config.json generation_config.json preprocessor_config.json tokenizer.json tokenizer_config.json special_tokens_map.json added_tokens.json merges.txt vocab.json README.md onnx/encoder_model_q4.onnx onnx/decoder_model_merged_q4.onnx; do
  curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 "$BASE/$f" -o "$DEST/models/$MODEL/$f"
  test -s "$DEST/models/$MODEL/$f"
done
cp node_modules/@huggingface/transformers/dist/transformers.web.min.js "$DEST/"
cp node_modules/@huggingface/transformers/dist/ort-wasm-simd-threaded.jsep.{mjs,wasm} "$DEST/"
cp node_modules/@huggingface/transformers/LICENSE "$DEST/TRANSFORMERS-LICENSE.txt"
for f in LICENSE LICENSE.txt ThirdPartyNotices.txt; do
  if [[ -f "node_modules/onnxruntime-web/$f" ]]; then cp "node_modules/onnxruntime-web/$f" "$DEST/ORT-$f"; fi
done
printf 'Model: %s\nRevision: %s\nModel card declares Apache-2.0; experimental debug only.\n' "$MODEL" "$REV" > "$DEST/MODEL-NOTICE.txt"
(cd "$DEST" && find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS)

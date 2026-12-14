#!/usr/bin/env bash
set -euo pipefail
MODEL="onnx-community/TexTeller3-ONNX"
REV="ed90c61"
BASE="https://huggingface.co/$MODEL/resolve/$REV"
DEST="$1"
MODE="$2"
QA_MODEL="onnx-community/xlm-roberta-base-squad2-distilled-ONNX"
QA_REV="484112f"
mkdir -p "$DEST/models"
npm install --no-save --no-audit --no-fund @huggingface/transformers@3.8.1
if [[ "$MODE" == math || "$MODE" == math-fp32 ]]; then
mkdir -p "$DEST/models/$MODEL/onnx"
SUFFIX="_quantized"
if [[ "$MODE" == math-fp32 ]]; then SUFFIX=""; fi
for f in config.json generation_config.json preprocessor_config.json tokenizer.json tokenizer_config.json special_tokens_map.json added_tokens.json merges.txt vocab.json README.md "onnx/encoder_model${SUFFIX}.onnx" "onnx/decoder_model_merged${SUFFIX}.onnx"; do
  curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 "$BASE/$f" -o "$DEST/models/$MODEL/$f"
  test -s "$DEST/models/$MODEL/$f"
done
elif [[ "$MODE" == texteller-direct || "$MODE" == all-in-one ]]; then
  mkdir -p "$DEST/models/$MODEL/onnx"
  for f in config.json generation_config.json preprocessor_config.json tokenizer.json tokenizer_config.json special_tokens_map.json added_tokens.json merges.txt vocab.json README.md onnx/encoder_model_quantized.onnx onnx/decoder_model_quantized.onnx; do
    curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 "$BASE/$f" -o "$DEST/models/$MODEL/$f"
    test -s "$DEST/models/$MODEL/$f"
  done
elif [[ "$MODE" == nougat ]]; then
  MODEL="onnx-community/nougat-latex-base-ONNX"
  REV="114e14f"
  mkdir -p "$DEST/models/$MODEL/onnx"
  for f in config.json generation_config.json preprocessor_config.json tokenizer.json tokenizer_config.json special_tokens_map.json README.md onnx/encoder_model_quantized.onnx onnx/decoder_model_quantized.onnx; do
    curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 "https://huggingface.co/$MODEL/resolve/$REV/$f" -o "$DEST/models/$MODEL/$f"
    test -s "$DEST/models/$MODEL/$f"
  done
elif [[ "$MODE" == assistant ]]; then
  MODEL="onnx-community/Qwen2.5-0.5B-Instruct"
  REV="516c8d0"
  mkdir -p "$DEST/models/$MODEL/onnx"
  for f in config.json generation_config.json tokenizer.json tokenizer_config.json special_tokens_map.json README.md onnx/model_quantized.onnx; do
    curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 "https://huggingface.co/$MODEL/resolve/$REV/$f" -o "$DEST/models/$MODEL/$f"
    test -s "$DEST/models/$MODEL/$f"
  done
elif [[ "$MODE" == extractive ]]; then
  MODEL="$QA_MODEL"
  REV="$QA_REV"
elif [[ "$MODE" == semantic ]]; then
  MODEL="Xenova/paraphrase-multilingual-MiniLM-L12-v2"
  REV="2c4055b"
else
  echo "Expected all-in-one, math, math-fp32, texteller-direct, nougat, assistant, extractive or semantic mode"; exit 1
fi
# The combined APK uses one shared copy of MiniLM and the browser runtime.
if [[ "$MODE" == extractive || "$MODE" == all-in-one ]]; then
  mkdir -p "$DEST/models/$QA_MODEL/onnx"
  for f in config.json tokenizer.json tokenizer_config.json special_tokens_map.json README.md onnx/model_quantized.onnx; do
    curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 "https://huggingface.co/$QA_MODEL/resolve/$QA_REV/$f" -o "$DEST/models/$QA_MODEL/$f"
    test -s "$DEST/models/$QA_MODEL/$f"
  done
  curl --fail --location --retry 3 --connect-timeout 30 --max-time 60 "https://huggingface.co/deepset/xlm-roberta-base-squad2-distilled/raw/main/README.md" -o "$DEST/models/$QA_MODEL/BASE-MODEL-CARD.md"
fi
EMBED="Xenova/paraphrase-multilingual-MiniLM-L12-v2"
EMBED_REV="2c4055b"
mkdir -p "$DEST/models/$EMBED/onnx"
for f in config.json tokenizer.json tokenizer_config.json special_tokens_map.json unigram.json README.md onnx/model_quantized.onnx; do
  curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 "https://huggingface.co/$EMBED/resolve/$EMBED_REV/$f" -o "$DEST/models/$EMBED/$f"
  test -s "$DEST/models/$EMBED/$f"
done
# The .web distribution imports bare Node package names. A WebView needs
# the browser bundle that already contains onnxruntime-web and -common.
cp node_modules/@huggingface/transformers/dist/transformers.min.js "$DEST/"
node --experimental-vm-modules --input-type=module - "$DEST/transformers.min.js" <<'NODE'
import {readFileSync} from 'node:fs';
import {SourceTextModule} from 'node:vm';
const mod=new SourceTextModule(readFileSync(process.argv[2],'utf8'));
if(mod.dependencySpecifiers.length) throw Error('Expected a standalone browser module, got imports: '+mod.dependencySpecifiers.join(', '));
NODE
cp node_modules/@huggingface/transformers/dist/ort-wasm-simd-threaded.jsep.{mjs,wasm} "$DEST/"
if [[ "$MODE" == texteller-direct || "$MODE" == all-in-one ]]; then
  mkdir -p "$DEST/ort-direct"
  cp node_modules/onnxruntime-web/dist/ort.wasm.min.mjs "$DEST/"
  cp node_modules/onnxruntime-web/dist/ort-wasm-simd-threaded.{mjs,wasm} "$DEST/ort-direct/"
fi
cp node_modules/@huggingface/transformers/LICENSE "$DEST/TRANSFORMERS-LICENSE.txt"
for f in LICENSE LICENSE.txt ThirdPartyNotices.txt; do
  if [[ -f "node_modules/onnxruntime-web/$f" ]]; then cp "node_modules/onnxruntime-web/$f" "$DEST/ORT-$f"; fi
done
printf 'Model: %s\nRevision: %s\nSee individual model cards and base-model notices; experimental debug only.\n' "$MODEL" "$REV" > "$DEST/MODEL-NOTICE.txt"
printf 'Embedding: %s\nRevision: %s\nBase model Apache-2.0: sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2\n' "$EMBED" "$EMBED_REV" >> "$DEST/MODEL-NOTICE.txt"
if [[ "$MODE" == all-in-one ]]; then
  printf 'Assistant: %s\nRevision: %s\n' "$QA_MODEL" "$QA_REV" >> "$DEST/MODEL-NOTICE.txt"
fi
(cd "$DEST" && find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS)

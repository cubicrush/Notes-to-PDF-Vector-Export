"""Check the signed all-in-one APK directly, including every packaged model weight."""
from hashlib import sha256
from pathlib import PurePosixPath
import sys
from zipfile import ZipFile

ROOT = "assets/ml/"
MODELS = {
    "Xenova/paraphrase-multilingual-MiniLM-L12-v2": ["model_quantized.onnx"],
    "onnx-community/TexTeller3-ONNX": ["encoder_model_quantized.onnx", "decoder_model_quantized.onnx"],
    "onnx-community/xlm-roberta-base-squad2-distilled-ONNX": ["model_quantized.onnx"],
}
RUNTIMES = [
    "transformers.min.js", "ort-wasm-simd-threaded.jsep.mjs", "ort-wasm-simd-threaded.jsep.wasm",
    "ort.wasm.min.mjs", "ort-direct/ort-wasm-simd-threaded.mjs", "ort-direct/ort-wasm-simd-threaded.wasm",
]


def verify(path):
    with ZipFile(path) as apk:
        names = set(apk.namelist())
        if len(names) != len(apk.infolist()):
            raise ValueError("Duplicate APK paths")
        weights = {f"models/{model}/onnx/{n}" for model, files in MODELS.items() for n in files}
        if {ROOT + w for w in weights} != {p for p in names if p.endswith(".onnx")}:
            raise ValueError("Unexpected or missing model weights")
        checksums = {}
        for line in apk.read(ROOT + "SHA256SUMS").decode().splitlines():
            digest, name = line.split(maxsplit=1)
            checksums[str(PurePosixPath(name))] = digest
        required = weights | set(RUNTIMES) | {"MODEL-NOTICE.txt"}
        for model in MODELS:
            for name in ("config.json", "tokenizer.json", "tokenizer_config.json", "README.md"):
                required.add(f"models/{model}/{name}")
        required.add("models/onnx-community/xlm-roberta-base-squad2-distilled-ONNX/BASE-MODEL-CARD.md")
        for name in sorted(required):
            hashed = sha256()
            with apk.open(ROOT + name) as stream:
                for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                    hashed.update(chunk)
            if hashed.hexdigest() != checksums[name] or apk.getinfo(ROOT + name).file_size == 0:
                raise ValueError("Mismatched or empty asset " + name)
        for name in ("assets/engine.js", "assets/sdocx_bg.wasm", "assets/diagram-tools.js",
                     "assets/math-neural.js", "assets/semantic-neural.js", "assets/assistant-neural.js",
                     "lib/arm64-v8a/libnotes_native.so", "lib/x86_64/libnotes_native.so"):
            if apk.getinfo(name).file_size == 0:
                raise ValueError("Empty asset " + name)
        print(f"UNIFIED_APK_ASSETS=PASS models={len(MODELS)} weights={len(weights)} checked={len(required)}")


if __name__ == "__main__":
    verify(sys.argv[1])

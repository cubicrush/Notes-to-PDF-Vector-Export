"""Independent PDF/A-2b verification; requires installed veraPDF CLI."""
import json
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

if len(sys.argv) != 3:
    raise SystemExit("Usage: validate-archive.py input.pdf report.xml")
source, report = map(Path, sys.argv[1:])
if not source.is_file():
    raise SystemExit("No PDF to validate")
run = subprocess.run(["verapdf", "--format", "xml", "--flavour", "2b", str(source.resolve())],
                     capture_output=True, timeout=180, check=False)
report.write_bytes(run.stdout)
root = ET.fromstring(run.stdout)
results = [node for node in root.iter() if node.tag.rsplit("}", 1)[-1] == "validationReport"]
ok = run.returncode == 0 and len(results) == 1 and results[0].get("isCompliant") == "true"
print(json.dumps({"profile": "PDF/A-2b", "compliant": ok, "validator_exit": run.returncode}))
if not ok:
    raise SystemExit(1)

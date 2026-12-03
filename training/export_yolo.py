"""Package an existing trained detection model for AION; no weights are fabricated."""
import argparse
import json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

def main():
    p = argparse.ArgumentParser()
    p.add_argument("weights", type=Path, help="Trained Ultralytics .pt checkpoint")
    p.add_argument("output", type=Path)
    p.add_argument("--imgsz", choices=[160, 224, 256, 320, 416, 640], type=int, default=320)
    # Verify the output coordinate convention against the actual exported model before packaging.
    p.add_argument("--coordinates", choices=["normalized","pixels"], required=True)
    args = p.parse_args()
    from ultralytics import YOLO
    import re
    model = YOLO(str(args.weights))
    if model.task != "detect":
        p.error("Detection checkpoints only")
    labels = [model.names[i] for i in range(len(model.names))]
    if not 1 <= len(labels) <= 100 or any(not re.fullmatch(r"[a-z0-9_]{1,40}", s) for s in labels):
        p.error("Use lowercase snake_case class labels, maximum 100")
    result = Path(model.export(format="tflite", imgsz=args.imgsz, nms=False, batch=1))
    if result.is_dir():
        files = list(result.glob("*float32.tflite"))
        if len(files) != 1:
            p.error("Select a single float32 TFLite output")
        result = files[0]
    if result.stat().st_size > 48 * 1024**2:
        p.error("Exceeded Android model budget")
    with ZipFile(args.output, "w", ZIP_DEFLATED) as z:
        z.write(result, "model.tflite")
        z.writestr("manifest.json", json.dumps(dict(labels=labels, coordinates=args.coordinates, objectness=False)))
    print(args.output)
if __name__ == "__main__":
    main()

from __future__ import annotations

import argparse
from pathlib import Path

from ultralytics import YOLO


def main() -> None:
    parser = argparse.ArgumentParser()
    root = Path(__file__).resolve().parent
    parser.add_argument("--data", type=Path, default=root / "dataset_v2" / "dataset.yaml")
    parser.add_argument("--epochs", type=int, default=30)
    parser.add_argument("--name", default="moving_obstacle_synthetic_v2")
    parser.add_argument("--batch", type=int, default=16)
    parser.add_argument(
        "--export-litert",
        action="store_true",
        help="Export best.pt to LiteRT/TFLite after training (Linux/macOS with current Ultralytics).",
    )
    args = parser.parse_args()

    model = YOLO("yolov8n.pt")
    result = model.train(
        data=str(args.data),
        imgsz=256,
        epochs=args.epochs,
        batch=args.batch,
        device="cpu",
        workers=0,
        cache=False,
        project=str(root / "runs"),
        name=args.name,
        exist_ok=True,
        # The three channels are time steps, not colours: any HSV jitter would
        # mix frames. Rotations/flips about the sensor keep the lidar geometry
        # valid; mosaic would move the sensor off-centre, so it stays off.
        hsv_h=0.0,
        hsv_s=0.0,
        hsv_v=0.0,
        degrees=180.0,
        fliplr=0.5,
        flipud=0.5,
        translate=0.05,
        scale=0.15,
        mosaic=0.0,
        mixup=0.0,
        patience=10,
        seed=20260903,
        deterministic=True,
        plots=True,
    )
    best = Path(result.save_dir) / "weights" / "best.pt"
    print(f"best checkpoint: {best}")
    if args.export_litert:
        try:
            exported = YOLO(str(best)).export(format="litert", imgsz=256, batch=1)
            print(f"exported model: {exported}")
        except Exception as error:
            print(f"LiteRT export skipped after training: {error}")
            print("The best PyTorch checkpoint remains valid and can be exported on Linux/macOS.")


if __name__ == "__main__":
    main()

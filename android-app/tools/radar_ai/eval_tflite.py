"""Evaluates an exported TFLite detector the way the Android app runs it.

Input is the image / 255 as float32 HWC (what RadarRaster.fill writes); the
output head is decoded and de-duplicated with the same rules as
RadarDetector.kt (score threshold, greedy NMS at IoU 0.45). A prediction counts
as a hit when it overlaps a label box with IoU >= 0.3.

Run with the export environment, which has TensorFlow:
  tools\\radar_ai\\.venv-export\\Scripts\\python.exe tools\\radar_ai\\eval_tflite.py MODEL.tflite
"""
from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

try:
    from ai_edge_litert.interpreter import Interpreter
except ImportError:  # TensorFlow bundles the same interpreter
    from tensorflow.lite.python.interpreter import Interpreter

SIZE = 256


def iou(a: np.ndarray, b: np.ndarray) -> float:
    left, right = max(a[0] - a[2] / 2, b[0] - b[2] / 2), min(a[0] + a[2] / 2, b[0] + b[2] / 2)
    top, bottom = max(a[1] - a[3] / 2, b[1] - b[3] / 2), min(a[1] + a[3] / 2, b[1] + b[3] / 2)
    inter = max(0.0, right - left) * max(0.0, bottom - top)
    union = a[2] * a[3] + b[2] * b[3] - inter
    return 0.0 if union <= 0 else inter / union


def decode(head: np.ndarray, threshold: float, iou_threshold: float = 0.45, max_targets: int = 8) -> list[np.ndarray]:
    scores = head[4]
    order = [i for i in np.argsort(-scores) if scores[i] >= threshold]
    if not order:
        return []
    normalised = all(head[0:4, i].max() <= 8.0 for i in order)  # same rule as RadarDetector.kt
    scale = SIZE if normalised else 1.0
    kept: list[np.ndarray] = []
    for i in order:
        box = np.array([head[0, i] * scale, head[1, i] * scale, head[2, i] * scale, head[3, i] * scale, scores[i]])
        if all(iou(k, box) <= iou_threshold for k in kept):
            kept.append(box)
        if len(kept) >= max_targets:
            break
    return kept


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("model", type=Path)
    parser.add_argument("--data", type=Path, default=Path(__file__).parent / "dataset_v2")
    parser.add_argument("--threshold", type=float, default=0.45)
    args = parser.parse_args()

    interpreter = Interpreter(model_path=str(args.model), num_threads=4)
    interpreter.allocate_tensors()
    inp, out = interpreter.get_input_details()[0], interpreter.get_output_details()[0]
    print(f"input {inp['shape']} {inp['dtype'].__name__}, output {out['shape']}")

    tp = fp = fn = 0
    negative_images = negative_images_with_fp = 0
    max_coord = 0.0
    images = sorted((args.data / "images" / "val").glob("*.png"))
    for path in images:
        image = np.asarray(Image.open(path).convert("RGB"), dtype=np.float32) / 255.0
        interpreter.set_tensor(inp["index"], image[None])
        interpreter.invoke()
        head = interpreter.get_tensor(out["index"])[0]
        max_coord = max(max_coord, float(head[0:4].max()))
        preds = decode(head, args.threshold)
        label_text = (args.data / "labels" / "val" / f"{path.stem}.txt").read_text(encoding="utf-8").strip()
        labels = [np.array([float(v) for v in line.split()[1:]]) * SIZE for line in label_text.splitlines() if line]
        matched = set()
        for pred in preds:
            best = max(range(len(labels)), key=lambda j: iou(labels[j], pred), default=None)
            if best is not None and best not in matched and iou(labels[best], pred) >= 0.3:
                matched.add(best)
                tp += 1
            else:
                fp += 1
        fn += len(labels) - len(matched)
        if not labels:
            negative_images += 1
            negative_images_with_fp += 1 if preds else 0

    precision = tp / (tp + fp) if tp + fp else 0.0
    recall = tp / (tp + fn) if tp + fn else 0.0
    print(f"images={len(images)} threshold={args.threshold} raw box max={max_coord:.3f} "
          f"({'normalised' if max_coord <= 8.0 else 'pixels'})")
    print(f"TP={tp} FP={fp} FN={fn} precision={precision:.3f} recall={recall:.3f}")
    print(f"scenes with no moving obstacle: {negative_images}, with a false alarm: {negative_images_with_fp} "
          f"({negative_images_with_fp / max(1, negative_images):.0%})")


if __name__ == "__main__":
    main()

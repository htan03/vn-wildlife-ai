from pathlib import Path
import importlib.util
import subprocess
import sys

# Cài thư viện nếu môi trường Kaggle chưa có
if importlib.util.find_spec("ultralytics") is None:
    subprocess.check_call([
        sys.executable, "-m", "pip", "install", "-q", "ultralytics"
    ])

import yaml
import torch
import ultralytics
from ultralytics import YOLO

assert torch.cuda.is_available(), (
    "Chưa có GPU"
)

# Tìm file data.yaml
yaml_files = list(Path("/kaggle/input").rglob("data.yaml"))
assert len(yaml_files) == 1, (
    f"Hiện tìm thấy {len(yaml_files)}: {yaml_files}"
)

source_yaml = yaml_files[0]
root = source_yaml.parent
config = yaml.safe_load(source_yaml.read_text(encoding="utf-8"))
names = config["names"]

assert len(names) == 15, f"Classes: {len(names)}"

candidates = {
    "train": ["train/images", "images/train"],
    "val":   ["valid/images", "val/images", "images/val"],
    "test":  ["test/images", "images/test"],
}

splits = {}
for split, options in candidates.items():
    matches = [p for p in options if (root / p).is_dir()]
    assert len(matches) == 1, (
        f"Không tìm được thư mục ảnh cho {split}. Đã thử: {options}"
    )
    splits[split] = matches[0]

image_extensions = {".jpg", ".jpeg", ".png", ".webp"}
total_images = 0
total_negatives = 0

for split, image_dir in splits.items():
    images = [
        p for p in (root / image_dir).rglob("*")
        if p.is_file() and p.suffix.lower() in image_extensions
    ]

    # Cấu trúc Roboflow: train/images <-> train/labels
    label_dir = (root / image_dir).parent / "labels"
    assert label_dir.is_dir(), f"Thiếu thư mục nhãn: {label_dir}"

    negatives = 0
    for image in images:
        label = label_dir / f"{image.stem}.txt"
        if not label.exists() or not label.read_text(
            encoding="utf-8"
        ).strip():
            negatives += 1

    total_images += len(images)
    total_negatives += negatives
    print(f"{split}: {len(images)} ảnh; {negatives} ảnh âm")

print("Tổng:", total_images, "ảnh;", total_negatives, "ảnh âm")
print("Dataset:", root)
print("Ultralytics:", ultralytics.__version__)
print("GPU:", torch.cuda.get_device_name(0))

assert total_images == 2932, (
    f"Số lượng ảnh: {total_images}. "
)
assert total_negatives == 100, (
    f"Số lượng ảnh âm: {total_negatives}. "
)


train_yaml = Path("/kaggle/working/vn_wildlife_v1.yaml")
train_yaml.write_text(
    yaml.safe_dump(
        {
            "path": str(root),
            "train": splits["train"],
            "val": splits["val"],
            "test": splits["test"],
            "names": names,
            "nc": 15,
        },
        allow_unicode=True,
        sort_keys=False,
    ),
    encoding="utf-8",
)

# Train và validation
model = YOLO("yolov8n.pt")
model.train(
    data=str(train_yaml),
    epochs=40,
    patience=10,
    imgsz=640,
    batch=16,
    device=0,
    workers=2,
    seed=42,
    project="/kaggle/working/vn_wildlife_runs",
    name="yolov8n_v1_baseline",
    save=True,
    save_period=10,
    plots=True,
)

print(
    "Đã xong!"
)

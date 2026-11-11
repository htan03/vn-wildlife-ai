from pathlib import Path
from collections import Counter
import csv
import yaml
import torch
from ultralytics import YOLO

EXPECTED = {
    "Bo_Rua_7_Cham", "Boi_Ca_Thuong", "Buom_Khe", "Cheo_Cheo",
    "Ech_Reu", "Ga_So_Nguc_Vay", "Hac_Co_Trang", "Hong_Hoang",
    "Khi_Duoi_Dai", "Ky_Da_Hoa", "Ran_Cap_Nia", "Ran_Luc",
    "Rua_Nui_Vang", "Soc_Bung_Do", "Te_Te_Java",
}
PROJECT = Path("/kaggle/working/vn_wildlife_runs")
RUN_NAME = "yolov8n_v3_70ep"
EPOCHS = 70
IMGSZ = 640
BATCH = 16
SUFFIXES = {".jpg", ".jpeg", ".png", ".webp"}

if not torch.cuda.is_available():
    raise RuntimeError("Chưa bật GPU")

# Tìm dataset V3
matches = []
for path in Path("/kaggle/input").rglob("data.yaml"):
    data = yaml.safe_load(path.read_text(encoding="utf-8"))
    raw = data.get("names", [])
    if isinstance(raw, dict):
        names = [str(raw[i] if i in raw else raw[str(i)])
                 for i in range(len(raw))]
    else:
        names = [str(x) for x in raw]

    if len(names) == 15 and set(names) == EXPECTED:
        matches.append((path, names))

if len(matches) != 1:
    raise RuntimeError(
        f"Dataset V3: "
        f"{[str(p) for p, _ in matches]}. "
    )

data_yaml, names = matches[0]
root = data_yaml.parent
train_images = root / "train" / "images"
val_images = next(
    (root / split / "images" for split in ("valid", "val")
     if (root / split / "images").is_dir()),
    None
)
if val_images is None:
    raise FileNotFoundError("Không thấy valid/images hoặc val/images")

def check_split(images_dir):
    labels_dir = images_dir.parent / "labels"
    if not images_dir.is_dir() or not labels_dir.is_dir():
        raise FileNotFoundError(f"Thiếu images/labels tại {images_dir.parent}")

    images = sorted(p for p in images_dir.iterdir()
                    if p.suffix.lower() in SUFFIXES)
    if not images:
        raise RuntimeError(f"Không có ảnh tại {images_dir}")

    counts = Counter()
    positive = negative = 0
    for image in images:
        label = labels_dir / f"{image.stem}.txt"
        lines = (label.read_text(encoding="utf-8").splitlines()
                 if label.is_file() else [])
        lines = [line for line in lines if line.strip()]

        if not lines:
            negative += 1
            continue

        positive += 1
        for line in lines:
            fields = line.split()
            if len(fields) != 5:
                raise ValueError(f"Nhãn không phải YOLO detection: {label}")
            class_id = int(fields[0])
            box = [float(v) for v in fields[1:]]
            if (not 0 <= class_id < 15
                or not all(0 <= v <= 1 for v in box)
                or box[2] <= 0 or box[3] <= 0):
                raise ValueError(f"Class hoặc tọa độ box không hợp lệ: {label}")
            counts[class_id] += 1

    # Chặn khi thiếu nhãn
    if positive < 0.8 * len(images):
        raise RuntimeError(
            f"{images_dir.parent.name}: chỉ {positive}/{len(images)} ảnh "
        )
    return len(images), positive, negative, counts

n_train, pos_train, neg_train, train_counts = check_split(train_images)
n_val, pos_val, neg_val, val_counts = check_split(val_images)

if any(train_counts[i] == 0 or val_counts[i] == 0 for i in range(15)):
    raise RuntimeError("Có lớp không có đối tượng ở Train hoặc Validation")

print("Dataset:", data_yaml)
print(f"Train: {n_train} ảnh | {pos_train} ảnh có đối tượng | {neg_train} ảnh âm")
print(f"Valid: {n_val} ảnh | {pos_val} ảnh có đối tượng | {neg_val} ảnh âm")
for i, name in enumerate(names):
    print(f"{i:2d} {name:24s} Train GT={train_counts[i]:4d} "
          f"Valid GT={val_counts[i]:3d}")
print("GPU:", torch.cuda.get_device_name(0))

config = Path("/kaggle/working/vn_wildlife_v3_train_val.yaml")
config.write_text(
    yaml.safe_dump({
        "train": str(train_images),
        "val": str(val_images),
        "nc": 15,
        "names": names,
    }, allow_unicode=True, sort_keys=False),
    encoding="utf-8",
)

def per_class_rows(metrics, epoch):
    box = metrics.box
    positions = {int(class_id): j
                 for j, class_id in enumerate(box.ap_class_index)}
    rows = []
    for class_id, name in enumerate(names):
        j = positions.get(class_id)
        values = ([round(float(x) * 100, 2)
                   for x in box.class_result(j)]
                  if j is not None else [None] * 4)
        rows.append([epoch, name, *values])
    return rows

model = YOLO("yolov8n.pt")  # COCO pretrained, không lấy V2 best.pt.
last_reported = 0

def report_epoch(trainer):
    global last_reported
    epoch = trainer.epoch + 1

    if epoch > EPOCHS or epoch <= last_reported:
        return

    metrics = getattr(trainer.validator, "metrics", None)
    if metrics is None or not hasattr(metrics, "box"):
        print(f"Epoch {epoch}: chưa có chỉ số từng lớp")
        return

    last_reported = epoch
    p, r, m50, m5095 = (float(x) * 100
                         for x in metrics.box.mean_results())
    print(f"\n VALIDATION - EPOCH {epoch}")
    print(f"Tổng: P={p:.2f}% | R={r:.2f}% | "
          f"mAP50={m50:.2f}% | mAP50-95={m5095:.2f}%")
    print(f"{'Lớp':25s} {'P':>8s} {'R':>8s} "
          f"{'mAP50':>8s} {'mAP50-95':>10s}")

    rows = per_class_rows(metrics, epoch)
    for _, name, p1, r1, ap50, ap5095 in rows:
        fmt = lambda v: "--" if v is None else f"{v:.2f}"
        print(f"{name:25s} {fmt(p1):>8s} {fmt(r1):>8s} "
              f"{fmt(ap50):>8s} {fmt(ap5095):>10s}")

    csv_path = Path(trainer.save_dir) / "per_class_each_epoch.csv"
    new_file = not csv_path.exists()
    with csv_path.open("a", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        if new_file:
            writer.writerow(["epoch", "class", "precision_pct",
                             "recall_pct", "map50_pct", "map50_95_pct"])
        writer.writerows(rows)

model.add_callback("on_fit_epoch_end", report_epoch)

model.train(
    data=str(config),
    epochs=EPOCHS,
    patience=15,
    imgsz=IMGSZ,
    batch=BATCH,
    device=0,
    workers=2,
    seed=42,
    project=str(PROJECT),
    name=RUN_NAME,
    save=True,
    save_period=10,
    plots=True,
    val=True,
)

run_dir = Path(model.trainer.save_dir)
best_path = run_dir / "weights" / "best.pt"
if not best_path.is_file():
    raise FileNotFoundError(f"Không tìm thấy best.pt: {best_path}")

print("\nĐÃ TRAIN XONG")
print("Best model:", best_path)
print("Chỉ số tổng:", run_dir / "results.csv")
print("Chỉ số từng lớp:", run_dir / "per_class_each_epoch.csv")
print("Thư mục ảnh/biểu đồ:", run_dir)
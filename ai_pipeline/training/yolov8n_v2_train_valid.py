from pathlib import Path
import csv
import yaml
from ultralytics import YOLO

# Tìm data.yaml của V2
matches = []
for path in Path("/kaggle/input").rglob("data.yaml"):
    data = yaml.safe_load(path.read_text(encoding="utf-8"))
    raw_names = data.get("names", [])
    names = (
        [raw_names[k] for k in sorted(raw_names, key=lambda x: int(x))]
        if isinstance(raw_names, dict) else list(raw_names)
    )
    # Kiểm tra thay đổi class
    if len(names) == 15 and "Ga_So_Nguc_Vay" in names and "Rong_Dat" not in names:
        matches.append((path, names))

if len(matches) != 1:
    raise RuntimeError(f"Đã tìm thấy: {matches}")

source_yaml, names = matches[0]
root = source_yaml.parent
train_images = root / "train" / "images"
val_images = root / "valid" / "images"
if not val_images.is_dir():
    val_images = root / "val" / "images"

if not train_images.is_dir() or not val_images.is_dir():
    raise FileNotFoundError(
        f"Kiểm tra thư mục ảnh: train={train_images}, validation={val_images}"
    )

# Tạo YAML riêng chỉ có Train và Validation
config_path = Path("/kaggle/working/vn_wildlife_v2_train_val.yaml")
config_path.write_text(
    yaml.safe_dump({
        "train": str(train_images),
        "val": str(val_images),
        "nc": 15,
        "names": names,
    }, allow_unicode=True, sort_keys=False),
    encoding="utf-8"
)

print("Dataset V2:", source_yaml)
print("15 lớp:", names)
print("Train:", train_images)
print("Validation:", val_images)

model = YOLO("yolov8n.pt")  # Trọng số pretrained
last_printed_epoch = 0

def print_validation_each_epoch(trainer):
    global last_printed_epoch

    epoch = trainer.epoch + 1
    if epoch <= last_printed_epoch:
        return

    metrics = trainer.validator.metrics
    if metrics is None:
        return

    last_printed_epoch = epoch
    box = metrics.box
    p, r, map50, map5095 = [100 * float(x) for x in box.mean_results()]

    print(f"\n VALIDATION - EPOCH {epoch}")
    print(
        f"TỔNG: P={p:.2f}% | R={r:.2f}% | "
        f"mAP50={map50:.2f}% | mAP50-95={map5095:.2f}%"
    )
    print(f"{'Lớp':24} {'P':>8} {'R':>8} {'mAP50':>9} {'mAP50-95':>11}")

    positions = {
        int(class_id): pos
        for pos, class_id in enumerate(box.ap_class_index)
    }

    csv_path = Path(trainer.save_dir) / "per_class_each_epoch.csv"
    with csv_path.open("a", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        if f.tell() == 0:
            writer.writerow(
                ["epoch", "class", "precision_pct", "recall_pct",
                 "map50_pct", "map50_95_pct"]
            )

        for class_id, name in enumerate(names):
            if class_id not in positions:
                print(f"{name:24} {'--':>8} {'--':>8} {'--':>9} {'--':>11}")
                continue

            values = [
                100 * float(x)
                for x in box.class_result(positions[class_id])
            ]
            print(
                f"{name:24} {values[0]:8.2f} {values[1]:8.2f} "
                f"{values[2]:9.2f} {values[3]:11.2f}"
            )
            writer.writerow([epoch, name, *[round(x, 2) for x in values]])

model.add_callback("on_fit_epoch_end", print_validation_each_epoch)

model.train(
    data=str(config_path),
    epochs=70,
    patience=15,
    imgsz=640,
    batch=16,
    device=0,
    workers=2,
    seed=42,
    project="/kaggle/working/vn_wildlife_runs",
    name="yolov8n_v2_70ep",
    save=True,
    save_period=10,
    plots=True,
)

run_dir = Path(model.trainer.save_dir)
print("\n Đã xong")
print("Model tốt nhất:", run_dir / "weights" / "best.pt")
print("Chỉ số tổng từng epoch:", run_dir / "results.csv")
print("Chỉ số từng lớp từng epoch:", run_dir / "per_class_each_epoch.csv")
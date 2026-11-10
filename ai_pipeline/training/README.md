# Training

Script huấn luyện YOLOv8n cho 15 class động vật hoang dã Việt Nam, chạy trên Kaggle (GPU).

| File | Mô tả |
|---|---|
| `yolov8n_v1_train_valid.py` | Baseline v1: kiểm tra dataset (2932 ảnh, 100 ảnh âm), train + validation 40 epochs |

## Cách chạy trên Kaggle

1. Thêm dataset (định dạng YOLO/Roboflow, có `data.yaml`) vào notebook qua **Add Input**.
2. Bật **GPU** trong Settings của notebook.
3. Copy nội dung script vào một cell và chạy.

Kết quả (weights, biểu đồ) nằm ở `/kaggle/working/vn_wildlife_runs/yolov8n_v1_baseline/`.
File `*.pt` không đưa lên git (đã chặn trong `.gitignore`).

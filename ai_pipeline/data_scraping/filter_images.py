import os
from PIL import Image

DATASET_FOLDER = "VN_Wildlife_Dataset"
MAX_SIZE_MB = 30
MAX_SIZE_BYTES = MAX_SIZE_MB * 1024 * 1024

def filter_images():
    if not os.path.exists(DATASET_FOLDER):
        print(f"Thư mục '{DATASET_FOLDER}' không tồn tại")
        return

    total_scanned = 0
    removed_corrupted = 0
    removed_oversized = 0

    for root, _, files in os.walk(DATASET_FOLDER):
        for file in files:
            if not file.lower().endswith(('.jpg', '.jpeg', '.png')):
                continue

            total_scanned += 1
            file_path = os.path.join(root, file)

            # Kiểm tra dung lượng file
            file_size = os.path.getsize(file_path)
            if file_size > MAX_SIZE_BYTES:
                print(f"[XÓA - Quá lớn {file_size / (1024*1024):.1f}MB]: {file}")
                os.remove(file_path)
                removed_oversized += 1
                continue

            # Kiểm tra ảnh không mở được bằng Pillow
            try:
                with Image.open(file_path) as img:
                    img.verify()  # Kiểm tra tính hợp lệ của file ảnh
            except Exception:
                print(f"Xóa file: {file}")
                try:
                    os.remove(file_path)
                except OSError:
                    pass
                removed_corrupted += 1

    print(f"Tổng số ảnh đã quét: {total_scanned}")
    print(f"Số ảnh đã xóa: {removed_corrupted}")
    print(f"Số ảnh >{MAX_SIZE_MB}MB đã xóa: {removed_oversized}")
    print(f"Số ảnh hợp lệ còn lại: {total_scanned - removed_corrupted - removed_oversized}")

if __name__ == "__main__":
    filter_images()
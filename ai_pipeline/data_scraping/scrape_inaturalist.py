import os
import requests
import time

SPECIES_LIST = {
    # Nhóm 1: Linh trưởng
    "Vooc_Cha_Va_Chan_Nau": "Pygathrix nemaeus",
    "Khi_Duoi_Dai": "Macaca fascicularis",
    "Cu_Li_Nho": "Nycticebus pygmaeus",
    # Nhóm 2: Bò sát & Lưỡng cư
    "Ran_Luc_Mep_Trang": "Trimeresurus albolabris",
    "Ran_Cap_Nia_Nam": "Bungarus candidus",
    "Ech_Reu": "Theloderma corticale",
    # Nhóm 3: Thú hoang dã
    "Meo_Rung": "Prionailurus bengalensis",
    "Te_Te_Java": "Manis javanica",
    "Soc_Bung_Do": "Callosciurus erythraeus",
    # Nhóm 4: Chim
    "Hong_Hoang": "Buceros bicornis",
    "Boi_Ca_Thuong": "Alcedo atthis",
    "Ga_Loi_Trang": "Lophura nycthemera",
    # Nhóm 5: Côn trùng
    "Buom_Khe": "Attacus atlas",
    "Bo_Ngua": "Tenodera sinensis", 
    "Bo_Rua_7_Cham": "Coccinella septempunctata"
}

TARGET_IMAGES_PER_SPECIES = 200
BASE_API_URL = "https://api.inaturalist.org/v1/observations"
HEADERS = {"User-Agent": "VN_Wildlife_Wiki_Student_Project/1.0"}
MAIN_FOLDER = "VN_Wildlife_Dataset"

def create_folder(path):
    if not os.path.exists(path):
        os.makedirs(path)

# Thử tải lại 3 lần nếu bị nghẽn mạng
def download_image_with_retry(url, filepath, max_retries=3):
    for attempt in range(max_retries):
        try:
            img_data = requests.get(url, headers=HEADERS, timeout=15).content
            with open(filepath, "wb") as f:
                f.write(img_data)
            return True
        except requests.exceptions.RequestException:
            if attempt == max_retries - 1:
                return False
            time.sleep(2)
    return False

def scrape_inaturalist():
    create_folder(MAIN_FOLDER)
    print(f"Bắt đầu thu thập dữ liệu")

    for folder_name, scientific_name in SPECIES_LIST.items():
        species_folder = os.path.join(MAIN_FOLDER, folder_name)
        create_folder(species_folder)
        
        # Đếm số lượng ảnh hiện có trong thư mục
        existing_files = [f for f in os.listdir(species_folder) if f.endswith('.jpg')]
        downloaded_count = len(existing_files)

        if downloaded_count >= TARGET_IMAGES_PER_SPECIES:
            print(f"[\u2713] {folder_name}: Đã có đủ {downloaded_count} ảnh. Bỏ qua.")
            continue

        print(f"\nĐang cào tiếp: {scientific_name} -> {folder_name} (Đã có: {downloaded_count}/{TARGET_IMAGES_PER_SPECIES})")
        page = 1

        while downloaded_count < TARGET_IMAGES_PER_SPECIES:
            params = {
                "taxon_name": scientific_name,
                "quality_grade": "research",
                "has": "photos",
                "per_page": 100,
                "page": page
            }

            try:
                response = requests.get(BASE_API_URL, headers=HEADERS, params=params)
                response.raise_for_status()
                data = response.json()
                
                results = data.get("results", [])
                if not results:
                    print(f" Đã hết dữ liệu iNaturalist ở trang {page}.")
                    break

                for obs in results:
                    if downloaded_count >= TARGET_IMAGES_PER_SPECIES:
                        break

                    photos = obs.get("photos", [])
                    if not photos:
                        continue

                    # Lấy ID của bức ảnh để làm tên file, chống trùng lặp
                    photo_id = photos[0].get("id", "")
                    photo_url = photos[0].get("url", "")
                    
                    if not photo_id or not photo_url:
                        continue

                    file_name = f"{folder_name}_{photo_id}.jpg"
                    file_path = os.path.join(species_folder, file_name)

                    if file_name in existing_files:
                        continue

                    medium_url = photo_url.replace("square", "medium")
                    
                    if download_image_with_retry(medium_url, file_path):
                        existing_files.append(file_name) # Cập nhật danh sách
                        downloaded_count += 1
                        if downloaded_count % 10 == 0:
                            print(f"  -> Đã tải {downloaded_count}/{TARGET_IMAGES_PER_SPECIES} ảnh")
                    else:
                        print(f"  -> Lỗi mạng, bỏ qua 1 ảnh của {folder_name}.")
                        
            except requests.exceptions.RequestException as e:
                print(f"  -> Lỗi API ở trang {page}: {e}")
                break

            page += 1
            time.sleep(2)

if __name__ == "__main__":
    scrape_inaturalist()
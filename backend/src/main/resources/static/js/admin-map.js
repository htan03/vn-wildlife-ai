// Trang Bản đồ nội bộ (REQ-28): tải ghi nhận từ API admin rồi vẽ lên bản đồ Leaflet.
(() => {
  'use strict';
  const canvas = document.getElementById('observationMap');
  const filter = document.getElementById('speciesFilter');
  const status = document.getElementById('mapStatus');

  function showStatus(message, isError = false) {
    status.textContent = message;
    status.classList.toggle('is-error', isError);
  }

  // L là biến do Leaflet tạo ra. Mất mạng thì thư viện không tải được và L không tồn tại.
  if (!window.L) {
    showStatus('Không tải được bản đồ. Vui lòng kiểm tra kết nối mạng.', true);
    return;
  }

  // (1) Tạo bản đồ, ban đầu nhìn toàn Việt Nam: [vĩ độ, kinh độ], mức phóng to
  const map = L.map(canvas).setView([16.0, 107.5], 6);
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    // OpenStreetMap bắt buộc ghi nguồn khi dùng bản đồ của họ
    attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
  }).on('tileerror', () => showStatus('Không tải được nền bản đồ. Vui lòng kiểm tra kết nối mạng.', true))
    .addTo(map);
  const points = L.layerGroup().addTo(map); // nhóm chứa các điểm, để xóa và vẽ lại khi đổi bộ lọc

  const formatDate = new Intl.DateTimeFormat('vi-VN', {
    day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
    timeZone: 'Asia/Ho_Chi_Minh'
  });

  // (2) Nội dung hiện ra khi bấm vào một điểm
  function popupContent(items) {
    const box = document.createElement('div');
    box.className = 'map-popup';
    items.forEach(item => {
      const article = document.createElement('article');
      const name = document.createElement('strong');
      name.className = 'list-ellipsis';
      name.textContent = item.speciesName; // textContent: tên có chứa thẻ HTML cũng không bị chạy (NFR-04)
      name.title = name.textContent;
      article.append(name);
      const accuracy = item.accuracyMeters == null ? 'không có' : '±' + item.accuracyMeters.toLocaleString('vi-VN') + ' m';
      [
        'Mã đóng góp: ' + item.submissionId,
        'Ngày quan sát: ' + formatDate.format(new Date(item.capturedAt)),
        'Độ chính xác GPS: ' + accuracy
      ].forEach(text => {
        const line = document.createElement('div');
        line.textContent = text;
        article.append(line);
      });
      const sender = document.createElement('div');
      sender.className = 'list-ellipsis';
      sender.textContent = 'Người gửi: ' + item.senderName;
      sender.title = sender.textContent;
      article.append(sender);
      const link = document.createElement('a');
      link.href = canvas.dataset.detailUrl + item.submissionId;
      link.textContent = 'Xem chi tiết đóng góp';
      article.append(link);
      box.append(article);
    });
    return box;
  }

  // (3) Vẽ các điểm. Ghi nhận trùng tọa độ gộp vào một điểm, bấm vào thấy đủ từng ghi nhận.
  function draw(items) {
    points.clearLayers();
    const groups = new Map();
    items.forEach(item => {
      const key = item.latitude + ',' + item.longitude;
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(item);
    });
    groups.forEach(group => {
      L.circleMarker([group[0].latitude, group[0].longitude], {
        radius: group.length > 1 ? 11 : 8, color: '#fffefa', weight: 2, fillColor: '#a45237', fillOpacity: 0.9
      }).bindPopup(popupContent(group), { minWidth: 260 }).addTo(points);
    });
    // Phóng tới vùng có điểm; maxZoom tránh phóng quá sát khi chỉ có một điểm
    if (items.length) {
      map.fitBounds(items.map(item => [item.latitude, item.longitude]), { padding: [40, 40], maxZoom: 13 });
    }
    showStatus(items.length ? items.length + ' ghi nhận' : 'Chưa có ghi nhận đã duyệt có vị trí.');
  }

  // (4) Gọi API. speciesId rỗng -> lấy tất cả loài
  async function load(speciesId) {
    const query = speciesId ? '?speciesId=' + encodeURIComponent(speciesId) : '';
    const response = await fetch(canvas.dataset.observationsUrl + query, { headers: { Accept: 'application/json' } });
    if (!response.ok) throw new Error('HTTP ' + response.status);
    return response.json();
  }

  // (5) Bộ lọc chỉ liệt kê loài có điểm trên bản đồ, sắp theo tên tiếng Việt
  function fillFilter(items) {
    const names = new Map(items.map(item => [item.speciesId, item.speciesName]));
    [...names].sort((a, b) => a[1].localeCompare(b[1], 'vi')).forEach(([id, name]) => {
      filter.add(new Option(name, id));
    });
    filter.disabled = names.size === 0;
  }

  // (6) Tải rồi vẽ. latest bỏ qua phản hồi cũ về muộn khi admin đổi loài liên tục.
  let latest = 0;
  async function refresh(isFirstLoad) {
    const turn = ++latest;
    showStatus('Đang tải dữ liệu…');
    try {
      const items = await load(filter.value);
      if (turn !== latest) return;
      if (isFirstLoad) fillFilter(items);
      draw(items);
    } catch (error) {
      if (turn !== latest) return;
      points.clearLayers(); // không để điểm cũ khiến admin tưởng là kết quả mới
      showStatus('Không tải được dữ liệu bản đồ. Vui lòng tải lại trang.', true);
    }
  }
  filter.addEventListener('change', () => refresh(false));
  refresh(true);
})();

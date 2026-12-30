// Đo tải các API mà ứng dụng Flutter gọi, 20 người dùng đồng thời (NFR-01).
// k6 gửi yêu cầu HTTP giống ứng dụng, không mở giao diện Flutter.
import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';

const BASE = __ENV.BASE || 'http://127.0.0.1:8090';
const PASSWORD = __ENV.K6_PASSWORD;
const USERS = 20;

// Tên API trong kết quả. Mỗi API có một mốc p95 riêng.
const APIS = {
  login: 'Đăng nhập', refresh: 'Làm mới phiên', me: 'Hồ sơ của tôi',
  catalog: 'Danh mục nhận diện', notifications: 'Thông báo',
  species_list: 'Danh sách loài', species_detail: 'Chi tiết loài',
  map_species: 'Loài trên bản đồ', map_regions: 'Các vùng bản đồ', map_region: 'Chi tiết vùng',
  submissions: 'Đóng góp của tôi', submission_detail: 'Chi tiết đóng góp', submission_image: 'Ảnh đóng góp',
  diary: 'Nhật ký', diary_detail: 'Chi tiết nhật ký',
};
const thresholds = { checks: ['rate==1'], http_req_failed: ['rate==0'] };
for (const api in APIS) {
  thresholds[`http_req_duration{api:${api}}`] = ['p(95)<1000'];
  thresholds[`http_req_failed{api:${api}}`] = ['rate==0'];
}

export const options = {
  scenarios: {
    // 20 người cùng đăng nhập rồi làm mới phiên, mỗi người 3 lần
    dang_nhap: { executor: 'per-vu-iterations', exec: 'dangNhap', vus: USERS, iterations: 3, maxDuration: '15s' },
    // 20 người dùng ứng dụng liên tục trong 1 phút
    dung_app: { executor: 'constant-vus', exec: 'dungApp', vus: USERS, duration: '1m', startTime: '15s' },
  },
  thresholds,
  summaryTrendStats: ['avg', 'med', 'p(95)', 'max', 'count'],
};

function login(i) {
  return http.post(`${BASE}/api/auth/login`,
    JSON.stringify({ email: `k6.${i}@vnwildlife.test`, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' }, tags: { api: 'login' } });
}

function get(path, api, token) {
  const r = http.get(`${BASE}${path}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    tags: { api, name: api },
  });
  if (!check(r, { 'trả về 200': x => x.status === 200 })) console.error(`${api} trả về ${r.status}: ${r.body}`);
  return r;
}

// Đăng nhập sẵn 20 tài khoản để phần dùng ứng dụng không lẫn thời gian đăng nhập
export function setup() {
  const tokens = [];
  for (let i = 1; i <= USERS; i++) tokens.push(login(i).json('accessToken'));
  return tokens;
}

export function dangNhap() {
  const i = (exec.vu.idInTest - 1) % USERS + 1;
  const r = login(i);
  check(r, { 'đăng nhập 200': x => x.status === 200 });
  get('/api/me', 'me', r.json('accessToken'));
  const again = http.post(`${BASE}/api/auth/refresh`, JSON.stringify({ refreshToken: r.json('refreshToken') }),
    { headers: { 'Content-Type': 'application/json' }, tags: { api: 'refresh' } });
  check(again, { 'làm mới phiên 200': x => x.status === 200 });
  sleep(1);
}

const pick = list => list[Math.floor(Math.random() * list.length)];

export function dungApp(tokens) {
  const token = tokens[(exec.vu.idInTest - 1) % USERS];

  // 1. Mở ứng dụng
  get('/api/me', 'me', token);
  get('/api/species/recognition-catalog', 'catalog');
  get('/api/me/notifications?page=0&size=20', 'notifications', token);
  sleep(1);

  // 2. Tra cứu Wiki
  const species = get('/api/species?page=0&size=100', 'species_list').json('content');
  get(`/api/species/${pick(species).id}`, 'species_detail');
  sleep(1);

  // 3. Bản đồ thực địa, khung nhìn bao trùm Việt Nam
  const view = 'south=8&west=102&north=24&east=110';
  get('/api/map/species', 'map_species', token);
  const regions = get(`/api/map/regions?${view}`, 'map_regions', token).json('regions');
  get(`/api/map/regions/${encodeURIComponent(pick(regions).regionId)}?${view}`, 'map_region', token);
  sleep(1);

  // 4. Đóng góp của tôi
  const mine = get('/api/me/submissions?page=0&size=50', 'submissions', token).json('content');
  const one = pick(mine).id;
  get(`/api/me/submissions/${one}`, 'submission_detail', token);
  get(`/api/me/submissions/${one}/image`, 'submission_image', token);
  sleep(1);

  // 5. Nhật ký
  const diary = get('/api/me/diary?page=0&size=20', 'diary', token).json('content');
  get(`/api/me/diary/${pick(diary).id}`, 'diary_detail', token);
  sleep(1);
}

export function handleSummary(data) {
  const n = x => x.toFixed(1).replace('.', ',');
  const rows = [['API', 'Số lần', 'Trung bình (ms)', 'p95 (ms)', 'Lớn nhất (ms)', 'Lỗi', 'Đánh giá']];
  for (const api in APIS) {
    const m = data.metrics[`http_req_duration{api:${api}}`];
    if (!m || !m.values.count) { rows.push([APIS[api], '0', '-', '-', '-', '-', 'Không có dữ liệu']); continue; }
    const v = m.values, loi = data.metrics[`http_req_failed{api:${api}}`].values.passes;
    rows.push([APIS[api], String(v.count), n(v.avg), n(v['p(95)']), n(v.max), String(loi), v['p(95)'] < 1000 && loi === 0 ? 'Đạt' : 'Không đạt']);
  }
  const width = rows[0].map((_, c) => Math.max(...rows.map(r => r[c].length)));
  const table = rows.map(r => r.map((x, c) => x.padEnd(width[c])).join('  ')).join('\n');
  const c = data.metrics.checks.values, f = data.metrics.http_req_failed.values, q = data.metrics.http_reqs.values;
  const text = `ĐO TẢI API CỦA ỨNG DỤNG FLUTTER - 20 NGƯỜI DÙNG ĐỒNG THỜI\n\n${table}\n\n`
    + `Tổng số yêu cầu: ${q.count} (${n(q.rate)} yêu cầu/giây)\n`
    + `Yêu cầu lỗi: ${f.passes}\nKiểm tra đạt: ${c.passes}/${c.passes + c.fails}\n`;
  return { stdout: text, [__ENV.KET_QUA || 'ket-qua.txt']: text };
}

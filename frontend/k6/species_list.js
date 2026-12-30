// NFR-01: 20 người dùng đồng thời xem danh sách loài trong 30 giây
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://127.0.0.1:8090';
const loi5xx = new Counter('loi_5xx');

export const options = {
  vus: 20,
  duration: __ENV.NHAP ? '5s' : '30s',   // NHAP=1: chạy nháp cho máy chủ ổn định
  thresholds: {
    http_req_duration: ['p(95)<=1000'],
    http_req_failed: ['rate==0'],
    loi_5xx: ['count==0'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'max', 'count'],
};

export default function () {
  const r = http.get(`${BASE}/api/species?page=0&size=20`, { tags: { name: 'GET /api/species' } });
  loi5xx.add(r.status >= 500 ? 1 : 0);
  if (r.status !== 200) console.error(`Mã HTTP ${r.status}`);
  check(r, { 'danh sách loài trả về 200': x => x.status === 200 });
  sleep(1);
}

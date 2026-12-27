// NFR-01: 20 người dùng đồng thời xem danh sách và chi tiết loài trong 1 phút
import http from 'k6/http';
import { check, sleep } from 'k6';
const BASE = 'http://127.0.0.1:8080';
export const options = {
  vus: 20,
  duration: '1m',
  thresholds: {
    'http_req_duration{api:list}': ['p(95)<1000'],
    'http_req_duration{api:detail}': ['p(95)<1000'],
    http_req_failed: ['rate==0'],
  },
};
export function setup() {
  return http.get(`${BASE}/api/species?size=100`).json('content').map(s => s.id);
}
export default function (ids) {
  const list = http.get(`${BASE}/api/species?page=0&size=20&keyword=r`, { tags: { api: 'list' } });
  check(list, { 'danh sách 200': r => r.status === 200 });
  const id = ids[Math.floor(Math.random() * ids.length)];
  const detail = http.get(`${BASE}/api/species/${id}`, { tags: { api: 'detail' } });
  check(detail, { 'chi tiết 200': r => r.status === 200 });
  sleep(1);
}

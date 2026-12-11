// 캐시 실험: GET /api/contents/{id}를 고정 요청량(constant-arrival-rate)으로 보낸다.
// warmup → low → high 단계를 phase 태그로 구분한다. 실행 방법은 cache-experiment-guide.md 참고.
import http from 'k6/http';
import { check } from 'k6';
import { SharedArray } from 'k6/data';
import { textSummary } from 'https://jslib.k6.io/k6-summary/0.1.0/index.js';
import { signIn } from './lib/auth.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const WORKLOAD = __ENV.WORKLOAD || 'spread';
const RATE_LOW = Number(__ENV.RATE_LOW || 100);
const RATE_HIGH = Number(__ENV.RATE_HIGH || 200);
const STAGE = __ENV.STAGE_DURATION || '2m';
const WARMUP = __ENV.WARMUP_DURATION || '30s';
const RESULT_FILE = __ENV.RESULT_FILE || 'result.json';

if (!['hotkey', 'spread'].includes(WORKLOAD)) throw new Error(`WORKLOAD must be hotkey|spread: ${WORKLOAD}`);

const ids = new SharedArray('content-ids', () => JSON.parse(open('./data/content-ids.json')));

const seconds = (d) => Number(d.slice(0, -1)) * { s: 1, m: 60 }[d.slice(-1)];
const stage = (phase, rate, startSec, duration) => ({
  executor: 'constant-arrival-rate',
  rate,
  timeUnit: '1s',
  duration,
  startTime: `${startSec}s`,
  preAllocatedVUs: 50,
  maxVUs: 300,
  tags: { phase },
});

export const options = {
  scenarios: {
    warmup: stage('warmup', RATE_LOW, 0, WARMUP),
    low: stage('low', RATE_LOW, seconds(WARMUP), STAGE),
    high: stage('high', RATE_HIGH, seconds(WARMUP) + seconds(STAGE), STAGE),
  },
  thresholds: {
    'http_req_failed{phase:low}': ['rate<0.01'],
    'http_req_failed{phase:high}': ['rate<0.01'],
    // phase별 지연 시간을 summary에 남기기 위한 항상-통과 기준
    'http_req_duration{phase:low}': ['p(95)>=0'],
    'http_req_duration{phase:high}': ['p(95)>=0'],
  },
  summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  return { token: signIn(BASE_URL, __ENV.K6_EMAIL, __ENV.K6_PASSWORD) };
}

let errors = 0;
export default function (data) {
  const id = WORKLOAD === 'hotkey' ? ids[0] : ids[Math.floor(Math.random() * ids.length)];
  const res = http.get(`${BASE_URL}/api/contents/${id}`, {
    headers: { Authorization: `Bearer ${data.token}` },
    tags: { name: 'GET /api/contents/{id}' },
  });
  if (!check(res, { 'status is 200': (r) => r.status === 200 }) && errors++ < 10) {
    console.error(res.status, res.url);
  }
}

export function handleSummary(data) {
  return {
    [RESULT_FILE]: JSON.stringify(data),
    stdout: textSummary(data, { indent: ' ', enableColors: false }),
  };
}

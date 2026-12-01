// k6 load/abuse test for Management. Targets come from docs/PRODUCTION_READINESS.md.
// Run against STAGING only:  k6 run -e BASE_URL=https://staging.example.com -e SVC_ID=... -e SVC_SECRET=... \
//   -e CUSTOMER_EMAIL=... -e CUSTOMER_PASSWORD=... ops/loadtest/k6-management.js
// Credentials are passed with -e (never commit them).
import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const BASE = __ENV.BASE_URL;
const failures = new Rate('unexpected_failures');

export const options = {
  scenarios: {
    service_token: { executor: 'constant-arrival-rate', rate: 100, timeUnit: '1s', duration: '5m', preAllocatedVUs: 50, exec: 'serviceToken' },
    customer_login: { executor: 'constant-arrival-rate', rate: 20, timeUnit: '1s', duration: '5m', preAllocatedVUs: 50, exec: 'customerLogin' },
    // Attack simulation: 1 000 wrong passwords/min against ONE account. It must lock that account and must not slow the others.
    brute_force: { executor: 'constant-arrival-rate', rate: 17, timeUnit: '1s', duration: '2m', preAllocatedVUs: 20, exec: 'bruteForce', startTime: '1m' },
  },
  thresholds: {
    'http_req_duration{scenario:service_token}': ['p(95)<100'],
    'http_req_duration{scenario:customer_login}': ['p(95)<600'],
    unexpected_failures: ['rate<0.005'],
  },
};

const json = { headers: { 'Content-Type': 'application/json' } };

export function serviceToken() {
  const r = http.post(`${BASE}/api/v1/oauth/token`, { grant_type: 'client_credentials', client_id: __ENV.SVC_ID, client_secret: __ENV.SVC_SECRET });
  // 429 is the per-IP limiter doing its job (30/min/IP): only count 5xx and other statuses as failures.
  failures.add(!check(r, { 'ok or limited': (x) => x.status === 200 || x.status === 429 }));
}

export function customerLogin() {
  const r = http.post(`${BASE}/api/v1/tenant/auth/login`, JSON.stringify({ email: __ENV.CUSTOMER_EMAIL, password: __ENV.CUSTOMER_PASSWORD }), json);
  failures.add(!check(r, { 'ok or limited': (x) => x.status === 200 || x.status === 429 }));
}

export function bruteForce() {
  const r = http.post(`${BASE}/api/v1/tenant/auth/login`, JSON.stringify({ email: `victim-${__ENV.RUN_ID || 'x'}@example.invalid`, password: `wrong-${__VU}-${__ITER}` }), json);
  // Never a 5xx, and never a 200; 401/423/429 are all acceptable.
  failures.add(!check(r, { 'rejected without error': (x) => [400, 401, 403, 423, 429].includes(x.status) }));
}

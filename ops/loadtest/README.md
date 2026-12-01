# Load tests

`k6-management.js` exercises the token endpoint, customer login and a brute-force simulation. Run it against **staging**, with
the staging service account and a dedicated customer user, never against production.

Pass criteria are the thresholds in the script plus: during `brute_force` the legitimate `customer_login` p95 must stay within target.
Record the results in `docs/PRODUCTION_READINESS.md` (item 14) with the date and the commit tested.
CMS read targets (300 RPS, p95 ≤ 250 ms) and Commerce checkout targets (50 RPS) need their own scripts once those services have a staging environment.

#!/usr/bin/env python3
"""FA-WSRS 轻量压测：门店端关键链路（登录/扫码解析/查单/大屏聚合）+ 报单写路径
用法：python3 deploy/perf-test.py [base_url]   默认 http://localhost:8081
注意：会对演示租户 100001 产生少量演示订单（写路径 20 单）"""
import json, statistics, sys, time, urllib.request, concurrent.futures

BASE = sys.argv[1] if len(sys.argv) > 1 else 'http://localhost:8081'
ADMIN_CLIENT = 'e5cd7e4891bf95d1d19206ce24a7b32e'

def call(method, path, body=None, token=None, client='fawrsapp'):
    req = urllib.request.Request(BASE + path, method=method)
    req.add_header('clientid', client)
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    data = json.dumps(body).encode() if body is not None else None
    start = time.perf_counter()
    with urllib.request.urlopen(req, data=data, timeout=30) as resp:
        payload = json.loads(resp.read())
    ms = (time.perf_counter() - start) * 1000
    return ms, payload

def pct(values, p):
    values = sorted(values)
    return values[min(len(values) - 1, int(len(values) * p))]

def bench(name, fn, concurrency=10, total=100):
    with concurrent.futures.ThreadPoolExecutor(max_workers=concurrency) as pool:
        lat = [r[0] if isinstance(r, tuple) else r for r in pool.map(lambda _: fn(), range(total))]
    print(f'{name}: n={total} 并发={concurrency} avg={statistics.mean(lat):.1f}ms p50={pct(lat,.5):.1f} p95={pct(lat,.95):.1f} max={max(lat):.1f}')
    return {'name': name, 'n': total, 'concurrency': concurrency, 'avg': round(statistics.mean(lat), 1),
            'p50': round(pct(lat, .5), 1), 'p95': round(pct(lat, .95), 1), 'max': round(max(lat), 1)}

# 登录压测会把先前提发的 token 挤出（同账号并发登录上限），因此先跑登录压测，再签发后续压测用 token
results = []
results.append(bench('门店登录 POST /store-api/auth/login',
                     lambda: call('POST', '/store-api/auth/login', {'identity': 'store', 'code': 'S001', 'password': '123456'})))

_, login_resp = call('POST', '/store-api/auth/login', {'identity': 'store', 'code': 'S001', 'password': '123456'})
token = login_resp['data']['access_token']
admin_login = call('POST', '/auth/login', {'tenantId': '100001', 'username': 'csa', 'password': '123456',
                                           'clientId': ADMIN_CLIENT, 'grantType': 'password'}, client=ADMIN_CLIENT)
admin_token = admin_login[1]['data']['access_token']

def ok(result):
    ms, resp = result
    assert resp['code'] == 200, resp
    return ms

results.append(bench('扫码解析 GET /store-api/sale/resolve/{barcode}',
                     lambda: ok(call('GET', '/store-api/sale/resolve/690000000001', token=token))))
results.append(bench('门店查单 GET /store-api/sale/page',
                     lambda: ok(call('GET', '/store-api/sale/page?pageNum=1&pageSize=10', token=token))))
results.append(bench('大屏聚合 GET /fawrs/screen/stats',
                     lambda: ok(call('GET', '/fawrs/screen/stats', token=admin_token, client=ADMIN_CLIENT))))

# 写路径：20 单（唯一 requestId，1 件）
def submit(i):
    ms, resp = call('POST', '/store-api/sale/submit',
                    {'requestId': f'perf-{int(time.time())}-{i}', 'items': [{'barcode': '690000000001', 'qty': 1}]}, token=token)
    assert resp['code'] == 200, resp
    return ms
lat = [submit(i) for i in range(20)]
print(f'报单写路径 POST /store-api/sale/submit: n=20 avg={statistics.mean(lat):.1f}ms p50={pct(lat,.5):.1f} p95={pct(lat,.95):.1f} max={max(lat):.1f}')
results.append({'name': '报单写路径 POST /store-api/sale/submit', 'n': 20, 'concurrency': 1,
                'avg': round(statistics.mean(lat), 1), 'p50': round(pct(lat, .5), 1),
                'p95': round(pct(lat, .95), 1), 'max': round(max(lat), 1)})

print('\nJSON:' + json.dumps(results, ensure_ascii=False))

#!/usr/bin/env python3
"""FA-WSRS 通道切换核查（M7）：逐通道健康检查，输出 OK/501/SKIP/FAIL + 原因
依赖服务端 GET /fawrs/platform/integration/check（平台管理员权限）。
用法：
  python3 deploy/channel-check.py [--base http://localhost:8081] [--tenant 000000]
                                  [--user admin] [--password admin123] [--phone 138xxxx]
选项：
  --phone   短信通道真实实发目标手机号（不传则仅校验凭证齐全，不实发）
退出码：0=无 FAIL；1=存在 FAIL（501/SKIP 不算失败，属于待配置/已关闭）"""
import argparse, json, sys, time, urllib.request, urllib.error

ADMIN_CLIENT = 'e5cd7e4891bf95d1d19206ce24a7b32e'
CHANNEL_NAMES = {'pay': '支付', 'sms': '短信', 'mp': '公众号', 'ocr': 'OCR', 'wechatopen': '第三方平台'}
STATUS_ICON = {'OK': '✅', '501': '🔶', 'SKIP': '⏭️', 'FAIL': '❌'}

def main():
    parser = argparse.ArgumentParser(description='FA-WSRS 通道切换核查')
    parser.add_argument('--base', default='http://localhost:8081')
    parser.add_argument('--tenant', default='000000')
    parser.add_argument('--user', default='admin')
    parser.add_argument('--password', default='admin123')
    parser.add_argument('--phone', default=None)
    args = parser.parse_args()

    def call(method, path, body=None, token=None):
        req = urllib.request.Request(args.base + path, method=method)
        req.add_header('clientid', ADMIN_CLIENT)
        req.add_header('Content-Type', 'application/json')
        if token:
            req.add_header('Authorization', 'Bearer ' + token)
        data = json.dumps(body).encode() if body is not None else None
        try:
            with urllib.request.urlopen(req, data=data, timeout=30) as resp:
                return json.loads(resp.read())
        except urllib.error.HTTPError as e:
            return json.loads(e.read())

    login = call('POST', '/auth/login', {'tenantId': args.tenant, 'username': args.user,
                                         'password': args.password, 'clientId': ADMIN_CLIENT, 'grantType': 'password'})
    assert login.get('code') == 200, f'平台登录失败：{login}'
    token = login['data']['access_token']

    path = '/fawrs/platform/integration/check' + (f'?phone={args.phone}' if args.phone else '')
    started = time.strftime('%Y-%m-%d %H:%M:%S')
    resp = call('GET', path, token=token)
    assert resp.get('code') == 200, f'通道核查失败：{resp}'

    channels = resp['data']['channels']
    print(f'\nFA-WSRS 通道切换核查  {started}  {args.base}')
    print('=' * 100)
    fail = 0
    for c in channels:
        icon = STATUS_ICON.get(c['status'], '❓')
        name = CHANNEL_NAMES.get(c['channel'], c['channel'])
        print(f"{icon} [{c['status']:>4}] {name:<6} provider={c['provider']:<10} {c['latencyMs']:>5}ms  {c['message']}")
        if c['status'] == 'FAIL':
            fail += 1
    print('=' * 100)
    print(resp['data']['summary'])
    if args.phone is None:
        print('提示：--phone <手机号> 可让短信通道真实实发一条验证（仅 aliyun provider 生效）')
    sys.exit(1 if fail else 0)

if __name__ == '__main__':
    main()

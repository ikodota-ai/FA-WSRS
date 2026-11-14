#!/usr/bin/env python3
"""模拟微信推送加密 component_verify_ticket（跨语言互操作演练：python 加密 → Java WXBizMsgCrypt 解密）
用法：python3 deploy/wx-ticket-push.py [--base http://localhost:8084]
      [--appid wxb11529c136998cb6] [--token pamtest] [--aeskey abc...EFG(43位)] [--ticket ticket@@@xxx]
算法与微信官方一致：AES-256-CBC（key=Base64(aesKey+'=')，iv=key前16字节）+ PKCS7(块32)；
明文 = random16 + len(4字节网络序) + innerXml + appId；msg_signature = SHA1(sort(token,ts,nonce,cipher))"""
import argparse, base64, hashlib, os, struct, subprocess, sys, urllib.parse, urllib.request

def main():
    p = argparse.ArgumentParser()
    p.add_argument('--base', default='http://localhost:8084')
    p.add_argument('--appid', default='wxb11529c136998cb6')
    p.add_argument('--token', default='pamtest')
    p.add_argument('--aeskey', default='abcdefghijklmnopqrstuvwxyz0123456789ABCDEFE')
    p.add_argument('--ticket', default='ticket@@@PY-DRILL-1')
    p.add_argument('--timestamp', default='1760000000')
    p.add_argument('--nonce', default='pynonce')
    args = p.parse_args()

    assert len(args.aeskey) == 43, 'EncodingAESKey 应为 43 位'
    key = base64.b64decode(args.aeskey + '=')
    inner = (f'<xml><AppId><![CDATA[{args.appid}]]></AppId>'
             f'<CreateTime>{args.timestamp}</CreateTime>'
             f'<InfoType><![CDATA[component_verify_ticket]]></InfoType>'
             f'<ComponentVerifyTicket><![CDATA[{args.ticket}]]></ComponentVerifyTicket></xml>')
    raw = os.urandom(16) + struct.pack('>I', len(inner.encode())) + inner.encode() + args.appid.encode()
    pad = 32 - len(raw) % 32
    raw += bytes([pad]) * pad
    cipher = subprocess.run(['openssl', 'enc', '-aes-256-cbc', '-K', key.hex(), '-iv', key[:16].hex(), '-nopad'],
                            input=raw, capture_output=True, check=True).stdout
    encrypt_b64 = base64.b64encode(cipher).decode()
    signature = hashlib.sha1(''.join(sorted([args.token, args.timestamp, args.nonce, encrypt_b64])).encode()).hexdigest()
    outer = f'<xml><AppId><![CDATA[{args.appid}]]></AppId><Encrypt><![CDATA[{encrypt_b64}]]></Encrypt></xml>'

    query = urllib.parse.urlencode({'msg_signature': signature, 'timestamp': args.timestamp, 'nonce': args.nonce})
    req = urllib.request.Request(f'{args.base}/fawrs/wechatopen/notify?{query}', data=outer.encode(),
                                 headers={'Content-Type': 'text/xml'}, method='POST')
    with urllib.request.urlopen(req, timeout=15) as resp:
        body = resp.read().decode()
    print(f'推送 encrypted component_verify_ticket → {args.base}  应答: {body}')
    sys.exit(0 if body.strip() == 'success' else 1)

if __name__ == '__main__':
    main()

#!/usr/bin/env python3
"""本地 Mock 微信 API 端点（M7 联调/演练用，非生产）
覆盖：第三方平台四接口 + 公众号 token + 网页授权换 openid。
用法：python3 deploy/mock-wechat-api.py [port]   默认 8099
服务端指向：FAWRS_INTEGRATION_MP_WECHAT_API_BASE=http://127.0.0.1:8099"""
import json, sys, urllib.parse
from http.server import BaseHTTPRequestHandler, HTTPServer

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8099

ROUTES = {
    '/cgi-bin/component/api_component_token':
        {'component_access_token': 'MOCK-API-COMP-TOKEN', 'expires_in': 7200},
    '/cgi-bin/component/api_create_preauthcode':
        {'pre_auth_code': 'MOCK-API-PREAUTH-1', 'expires_in': 600},
    '/cgi-bin/component/api_query_auth':
        {'authorization_info': {'authorizer_appid': 'wxMOCKAPIAPP1',
                                'authorizer_access_token': 'MOCK-API-ACC-TOKEN', 'expires_in': 7200,
                                'authorizer_refresh_token': 'MOCK-API-REF-TOKEN',
                                'func_info': [{'funcscope_category': {'id': 17}}]}},
    '/cgi-bin/component/api_authorizer_token':
        {'authorizer_access_token': 'MOCK-API-ACC-TOKEN-2', 'expires_in': 7200,
         'authorizer_refresh_token': 'MOCK-API-REF-TOKEN-2'},
    '/cgi-bin/token':
        {'access_token': 'MOCK-API-MP-TOKEN', 'expires_in': 7200},
}

class Handler(BaseHTTPRequestHandler):
    def _json(self, payload):
        body = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _handle(self):
        path = urllib.parse.urlparse(self.path).path
        if path == '/sns/oauth2/access_token':
            query = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
            code = (query.get('code') or [''])[0]
            if code == 'good':
                return self._json({'access_token': 'MOCK-API-WEB-TOKEN', 'expires_in': 7200,
                                   'openid': 'oMOCKAPI_openid_1', 'scope': 'snsapi_base'})
            return self._json({'errcode': 40029, 'errmsg': 'invalid code'})
        if path in ROUTES:
            print(f'[mock-wechat-api] {self.command} {path}')
            return self._json(ROUTES[path])
        self._json({'errcode': -1, 'errmsg': f'unknown path {path}'})

    do_GET = _handle
    do_POST = _handle

    def log_message(self, *args):
        pass

if __name__ == '__main__':
    print(f'[mock-wechat-api] listening on http://127.0.0.1:{PORT}')
    HTTPServer(('127.0.0.1', PORT), Handler).serve_forever()

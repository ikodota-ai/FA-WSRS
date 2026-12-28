package org.dromara.fawrs.risk.controller;

final class RiskHandlePage {

    static final String HTML = """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
          <meta charset="UTF-8">
          <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
          <meta name="referrer" content="no-referrer">
          <meta name="robots" content="noindex,nofollow">
          <title>售后风险处理</title>
          <style>
            :root { color-scheme: light; --ink:#17212b; --muted:#667085; --line:#dce2e8; --paper:#fff;
              --bg:#f2f4f6; --danger:#b42318; --danger-bg:#fff4f2; --success:#067647; --success-bg:#ecfdf3;
              --accent:#175cd3; --mono:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace; }
            * { box-sizing:border-box; }
            body { margin:0; background:var(--bg); color:var(--ink);
              font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif; }
            main { width:min(680px,100%); margin:0 auto; padding:20px 14px calc(32px + env(safe-area-inset-bottom)); }
            .masthead { padding:8px 4px 18px; }
            .eyebrow { color:var(--danger); font-size:12px; font-weight:700; letter-spacing:.12em; }
            h1 { margin:7px 0 6px; font-size:25px; line-height:1.25; }
            .sub { color:var(--muted); font-size:14px; line-height:1.6; }
            .card { background:var(--paper); border:1px solid var(--line); border-radius:14px; padding:18px;
              margin-bottom:14px; box-shadow:0 5px 18px rgba(23,33,43,.04); }
            .risk { border-left:4px solid var(--danger); background:var(--danger-bg); }
            .released { border-left-color:var(--success); background:var(--success-bg); }
            .target { font-size:21px; font-weight:700; word-break:break-all; margin:4px 0 10px; }
            .metrics { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:10px; margin-top:14px; }
            .metric { background:rgba(255,255,255,.72); border-radius:10px; padding:10px 12px; }
            .metric span { display:block; color:var(--muted); font-size:12px; margin-bottom:4px; }
            .metric strong { font-size:18px; font-variant-numeric:tabular-nums; }
            h2 { font-size:16px; margin:0 0 12px; }
            .event { padding:13px 0; border-top:1px solid var(--line); }
            .event:first-of-type { border-top:0; padding-top:0; }
            .event-head { display:flex; justify-content:space-between; gap:10px; font-size:13px; }
            .event-head strong { font-weight:650; }
            .event time { color:var(--muted); font-size:12px; white-space:nowrap; }
            .code { font-family:var(--mono); font-size:12px; word-break:break-all; margin:7px 0; }
            .meta { color:var(--muted); font-size:13px; line-height:1.65; }
            label { display:block; font-weight:650; font-size:14px; margin-bottom:8px; }
            textarea { width:100%; min-height:112px; resize:vertical; border:1px solid #b8c2cc; border-radius:10px;
              padding:12px; font:inherit; font-size:16px; line-height:1.5; color:var(--ink); background:#fff; }
            textarea:focus { outline:3px solid rgba(23,92,211,.14); border-color:var(--accent); }
            button { width:100%; border:0; border-radius:10px; padding:13px 16px; margin-top:12px;
              background:var(--danger); color:#fff; font:inherit; font-weight:700; font-size:16px; }
            button:disabled { opacity:.55; }
            button:focus-visible { outline:3px solid rgba(23,92,211,.3); outline-offset:2px; }
            .hint { color:var(--muted); font-size:12px; line-height:1.6; margin-top:9px; }
            .notice { padding:14px 16px; border-radius:12px; line-height:1.65; font-size:14px; }
            .notice.error { background:var(--danger-bg); color:var(--danger); border:1px solid #fecdca; }
            .notice.success { background:var(--success-bg); color:var(--success); border:1px solid #abefc6; }
            [hidden] { display:none !important; }
            .loading { color:var(--muted); text-align:center; padding:40px 0; }
          </style>
        </head>
        <body>
        <main>
          <header class="masthead">
            <div class="eyebrow">售后风控 · 负责人核实</div>
            <h1>异常退货预警</h1>
            <div class="sub">请核对以下溯源码与退货记录。解除只恢复当前预警的拦截状态，不会删除退货、支付或审计记录。</div>
          </header>
          <div id="loading" class="card loading">正在读取预警信息…</div>
          <div id="error" class="notice error" hidden></div>
          <section id="content" hidden>
            <div id="summary" class="card risk"></div>
            <div class="card">
              <h2>关联退货证据</h2>
              <div id="events"></div>
            </div>
            <div id="releaseForm" class="card">
              <label for="reason">解除原因</label>
              <textarea id="reason" maxlength="500" placeholder="请填写核实过程和解除依据，提交后会写入审计记录"></textarea>
              <button id="submit">确认核实并解除预警</button>
              <div class="hint">链接一次性使用，提交后立即失效。解除操作会保留完整审计记录。</div>
            </div>
            <div id="released" class="notice success" hidden></div>
          </section>
        </main>
        <script>
          (function () {
            var loading = document.getElementById('loading');
            var errorBox = document.getElementById('error');
            var content = document.getElementById('content');
            var summary = document.getElementById('summary');
            var eventsBox = document.getElementById('events');
            var releaseForm = document.getElementById('releaseForm');
            var releasedBox = document.getElementById('released');
            var reason = document.getElementById('reason');
            var submit = document.getElementById('submit');
            var typeNames = { CODE:'溯源码', STAFF:'店员', STORE:'门店' };

            function node(tag, className, text) {
              var element = document.createElement(tag);
              if (className) element.className = className;
              if (text !== null && text !== undefined) element.textContent = String(text);
              return element;
            }
            function showError(message) {
              loading.hidden = true;
              errorBox.hidden = false;
              errorBox.textContent = message || '处理链接无效或已过期，请联系管理员重新生成。';
            }
            function currentPath() {
              var path = location.pathname;
              return path.charAt(path.length - 1) === '/' ? path.slice(0, -1) : path;
            }
            function api(path, options) {
              return fetch(path, Object.assign({ headers:{ 'Accept':'application/json' }, cache:'no-store' }, options))
                .then(function (response) {
                  return response.json().catch(function () { return {}; }).then(function (body) {
                    if (!response.ok || body.code !== 200) {
                      throw new Error(body.msg || '请求失败，请稍后重试');
                    }
                    return body.data;
                  });
                });
            }
            function renderEvents(events) {
              eventsBox.replaceChildren();
              if (!events || !events.length) {
                eventsBox.appendChild(node('div', 'meta', '暂无关联退货明细。'));
                return;
              }
              events.forEach(function (event) {
                var item = node('article', 'event');
                var head = node('div', 'event-head');
                head.appendChild(node('strong', null, event.returnNo || event.orderNo || '退货记录'));
                head.appendChild(node('time', null, event.occurredTime || ''));
                item.appendChild(head);
                item.appendChild(node('div', 'code', event.uniqueValue || ''));
                item.appendChild(node('div', 'meta',
                  [event.storeName, event.staffName ? '上报店员：' + event.staffName : '',
                    event.orderNo ? '原销售单：' + event.orderNo : ''].filter(Boolean).join(' · ')));
                eventsBox.appendChild(item);
              });
            }
            function render(data) {
              var alert = data.alert || {};
              var isReleased = data.released || alert.status === 'RELEASED';
              loading.hidden = true;
              content.hidden = false;
              summary.classList.toggle('released', isReleased);
              summary.replaceChildren();
              summary.appendChild(node('div', 'eyebrow', typeNames[alert.type] || '售后风险'));
              summary.appendChild(node('div', 'target', alert.targetName || '未命名对象'));
              var metrics = node('div', 'metrics');
              var count = node('div', 'metric');
              count.appendChild(node('span', null, '累计异常退货'));
              count.appendChild(node('strong', null, (alert.triggerCount || 0) + ' 次'));
              var threshold = node('div', 'metric');
              threshold.appendChild(node('span', null, '预警阈值'));
              threshold.appendChild(node('strong', null, (alert.thresholdCount || 0) + ' 次'));
              metrics.appendChild(count);
              metrics.appendChild(threshold);
              summary.appendChild(metrics);
              renderEvents(data.events);
              if (isReleased) {
                releaseForm.hidden = true;
                releasedBox.hidden = false;
                releasedBox.textContent = '该预警已解除。' + (alert.releaseReason ? '原因：' + alert.releaseReason : '');
              } else {
                releaseForm.hidden = false;
              }
            }
            function load() {
              api(currentPath() + '/detail').then(render).catch(function (error) {
                showError(error.message);
              });
            }
            submit.addEventListener('click', function () {
              var cleanReason = reason.value.trim();
              if (!cleanReason) {
                reason.focus();
                reason.setCustomValidity('请填写解除原因');
                reason.reportValidity();
                return;
              }
              reason.setCustomValidity('');
              if (!window.confirm('确认核实无误并解除该预警？此操作不可撤销。')) return;
              submit.disabled = true;
              submit.textContent = '正在提交…';
              api(currentPath(), {
                method:'POST',
                headers:{ 'Content-Type':'application/json', 'Accept':'application/json' },
                body:JSON.stringify({ reason:cleanReason })
              }).then(load).catch(function (error) {
                window.alert(error.message);
                submit.disabled = false;
                submit.textContent = '确认核实并解除预警';
              });
            });
            reason.addEventListener('input', function () { reason.setCustomValidity(''); });
            load();
          })();
        </script>
        </body>
        </html>
        """;

    private RiskHandlePage() {
    }
}

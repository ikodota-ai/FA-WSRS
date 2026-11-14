<?php
/**
 * ============================================================
 *  博翔零售快速报销售系统 —— 智慧大屏（批发商端）
 *  文件：backend/admin/screen.php
 *  博翔软件 · 2026
 * ============================================================
 *
 *  深色科技风实时销售驾驶舱，自包含（无外部依赖）：
 *  - 今日销量（件）+ 销售额（¥）+ 单数 + 门店数，数字滚动动画
 *  - 全国门店分布图（省级点阵，可下钻到 市/区县）
 *  - 门店销售上传后，对应省份点「闪一下」
 *  - 门店排行 / 爆款 TOP（件数 + 金额）
 *  - 底部实时销售流水滚动
 *  - 每 4 秒自动刷新数据，时钟每秒走
 */

require_once __DIR__ . '/../lib/admin_auth.php';
admin_require_login(); // 未登录自动跳 /admin/login.php
?>
<!DOCTYPE html>
<html lang="zh">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>智慧大屏 · 博翔零售快速报销售系统</title>
<style>
  /* ================= 全局与背景 ================= */
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body { height: 100%; }
  body {
    font-family: -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif;
    background: #050b18; color: #dbeafe; overflow: hidden;
  }
  .screen { position: relative; height: 100vh; padding: 16px 20px 56px; }

  /* 网格背景 */
  .gridbg { position: absolute; inset: 0; pointer-events: none;
    background-image:
      linear-gradient(rgba(56,189,248,.06) 1px, transparent 1px),
      linear-gradient(90deg, rgba(56,189,248,.06) 1px, transparent 1px);
    background-size: 36px 36px; }

  /* 流光扫描线 */
  .scanline { position: absolute; left: 0; right: 0; height: 120px; pointer-events: none;
    background: linear-gradient(180deg, transparent, rgba(56,189,248,.10), transparent);
    animation: scan 6s linear infinite; }
  @keyframes scan { 0% { top: -130px; } 100% { top: 100%; } }

  /* ================= 标题 ================= */
  .head { position: relative; text-align: center; margin-bottom: 10px; }
  .head h1 { font-size: 24px; font-weight: 800; letter-spacing: 2px; color: #e0f2fe;
    text-shadow: 0 0 18px rgba(56,189,248,.7); }
  .head .clock { font-size: 12px; color: #64748b; margin-top: 4px; }

  /* ================= KPI ================= */
  .total { position: relative; text-align: center; font-size: 15px; color: #fbbf24; margin: 6px 0 10px; }
  .total b { font-size: 22px; }
  .kpis { position: relative; display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 12px; }
  .kpi { background: linear-gradient(160deg,#0c1830,#0a1226); border: 1px solid #1e3a5f;
    border-radius: 12px; padding: 13px; text-align: center; }
  .kpi .n { font-size: 27px; font-weight: 800; color: #38bdf8; text-shadow: 0 0 14px rgba(56,189,248,.6); }
  .kpi .n.gold { color: #fbbf24; text-shadow: 0 0 14px rgba(251,191,36,.6); }
  .kpi .l { font-size: 11px; color: #7dd3fc; margin-top: 4px; }

  /* ================= 主布局 ================= */
  .main { position: relative; display: grid; grid-template-columns: 1.6fr 1fr; gap: 14px; height: calc(100vh - 210px); }
  @media (max-width: 860px) { .main { grid-template-columns: 1fr; height: auto; } .kpis { grid-template-columns: repeat(2,1fr); } }

  .panel { background: linear-gradient(160deg,#0c1830,#0a1226); border: 1px solid #1e3a5f; border-radius: 12px; padding: 13px; overflow: hidden; }
  .panel .pt { font-size: 12px; color: #7dd3fc; margin-bottom: 9px; display: flex; justify-content: space-between; }
  .mapwrap { position: relative; }

  /* ================= 地图点位 ================= */
  svg text { fill: #94a3b8; font-size: 9px; }
  .pdot { fill: #22d3ee; cursor: pointer; transition: r .2s; }
  .pdot:hover { fill: #67e8f9; }
  .flash { animation: flash 1.4s ease-out infinite; transform-origin: center; transform-box: fill-box; }
  .ring { fill: none; stroke: #fbbf24; stroke-width: 2; animation: ring 1.6s ease-out infinite; transform-origin: center; transform-box: fill-box; }
  @keyframes flash { 0%,100% { opacity:.5; } 50% { opacity:1; } }
  @keyframes ring { 0% { transform: scale(.5); opacity:.95; } 100% { transform: scale(2.4); opacity:0; } }

  /* ================= 排行条 ================= */
  .barline { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; font-size: 11px; }
  .barline .name { width: 90px; color: #cbd5e1; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .barline .track { flex: 1; height: 10px; background: #13203a; border-radius: 5px; overflow: hidden; }
  .barline .fill { height: 100%; background: linear-gradient(90deg,#0ea5e9,#38bdf8); border-radius: 5px; transition: width .6s ease; }
  .barline .amt { color: #fbbf24; min-width: 92px; text-align: right; }

  /* ================= 下钻面板 ================= */
  .drill { position: absolute; top: 34px; left: 12px; width: 210px; background: rgba(10,18,38,.96);
    border: 1px solid #1e3a5f; border-radius: 10px; padding: 12px; display: none; z-index: 5; }
  .drill .dt { font-size: 12px; color: #fbbf24; margin-bottom: 8px; display: flex; justify-content: space-between; }
  .drill .line { font-size: 11px; color: #cbd5e1; padding: 4px 0; border-bottom: 1px solid #13203a; }

  /* ================= 底部流水 ================= */
  .ticker { position: absolute; left: 0; right: 0; bottom: 8px; height: 40px; background: #0a1226;
    border: 1px solid #1e3a5f; border-radius: 10px; overflow: hidden; display: flex; align-items: center; }
  .ticker .in { display: inline-flex; gap: 36px; white-space: nowrap; animation: tick 22s linear infinite; }
  @keyframes tick { 0% { transform: translateX(0); } 100% { transform: translateX(-50%); } }
  .ticker .it { font-size: 12px; color: #a5f3fc; }
  .ticker .it b { color: #fbbf24; }
</style>
</head>
<body>
<div class="screen">
  <div class="gridbg"></div>
  <div class="scanline"></div>

  <!-- 标题与时钟 -->
  <div class="head">
    <h1>博翔零售 · 实时销售驾驶舱</h1>
    <div class="clock" id="clock">--</div>
  </div>

  <!-- 今日合计 -->
  <div class="total">今日合计：<b id="tq">0</b> 件 · <b id="ta">¥0</b></div>

  <!-- KPI -->
  <div class="kpis">
    <div class="kpi"><div class="n" id="kQty">0</div><div class="l">今日销量（件）</div></div>
    <div class="kpi"><div class="n gold" id="kAmt">¥0</div><div class="l">今日销售额</div></div>
    <div class="kpi"><div class="n" id="kOrd">0</div><div class="l">今日单数</div></div>
    <div class="kpi"><div class="n" id="kStore">0</div><div class="l">在营门店</div></div>
  </div>

  <!-- 主区域 -->
  <div class="main">
    <!-- 左：地图 -->
    <div class="panel mapwrap" id="mapPanel">
      <div class="pt"><span>全国门店分布 · 点击省份下钻到市/区县</span><span style="color:#34d399;">● 实时</span></div>
      <svg id="map" viewBox="0 0 620 420" width="100%"></svg>
      <div class="drill" id="drill">
        <div class="dt"><span id="drillTitle">省份</span><span style="cursor:pointer;" onclick="closeDrill()">✕</span></div>
        <div id="drillBody"></div>
      </div>
    </div>

    <!-- 右：排行 -->
    <div style="display:flex; flex-direction:column; gap:12px;">
      <div class="panel">
        <div class="pt"><span>门店实时排行</span><span>件数 / 金额</span></div>
        <div id="storeRank"></div>
      </div>
      <div class="panel">
        <div class="pt"><span>爆款 TOP</span><span>件数 / 金额</span></div>
        <div id="productRank"></div>
      </div>
    </div>
  </div>

  <!-- 底部流水 -->
  <div class="ticker"><div class="in" id="ticker"></div></div>
</div>

<script>
/* =====================================================================
 * 智慧大屏前端逻辑（原生 JS，无依赖）
 * ===================================================================== */

// ---- 省级行政区坐标（约略点阵，用于全国分布示意） ----
var PROVINCES = {
  '黑龙江':[585,95],'吉林':[580,125],'辽宁':[565,155],
  '内蒙古':[400,95],'新疆':[85,150],'西藏':[140,235],'青海':[200,180],
  '甘肃':[255,160],'宁夏':[300,150],'陕西':[335,190],'山西':[385,165],
  '河北':[420,150],'北京':[435,135],'天津':[445,145],'山东':[460,180],
  '河南':[405,210],'江苏':[465,220],'安徽':[440,240],'上海':[490,238],
  '浙江':[480,265],'福建':[462,295],'江西':[435,278],'湖北':[390,252],
  '湖南':[378,288],'广东':[418,322],'广西':[355,332],'海南':[400,378],
  '重庆':[330,258],'四川':[280,242],'贵州':[312,292],'云南':[272,322],
  '台湾':[510,300],'香港':[430,348],'澳门':[420,355]
};

// ---- 大区标注（仅示意文字） ----
var REGIONS = [
  ['东北',560,70],['华北',390,120],['西北',200,150],
  ['华东',440,205],['华中',380,240],['华南',405,315],['西南',270,270]
];

// 数据状态：最近一次拿到的最大销售单 id（用于闪点检测）
var lastSeenId = 0;
// 需要闪烁的省份集合
var flashing = {};

// ---- 工具函数 ----
// 省份名归一化：去掉“省/市/自治区/特别行政区”等后缀
function normProvince(p) {
  if (!p) return '';
  return String(p).replace(/(省|市|壮族自治区|回族自治区|维吾尔自治区|自治区|特别行政区)$/, '');
}
// 金额格式化：>=1万显示“X.X万”，否则两位小数
function fmtMoney(n) {
  n = Number(n) || 0;
  return n >= 10000 ? (n / 10000).toFixed(1) + '万' : n.toFixed(2);
}
// 数字滚动动画（从当前值平滑到目标值）
function animateNum(el, target, suffix) {
  var from = Number(el.dataset.v || 0);
  var to = Number(target) || 0;
  var t0 = null;
  function step(ts) {
    if (!t0) t0 = ts;
    var p = Math.min(1, (ts - t0) / 600);
    var cur = Math.round(from + (to - from) * p);
    el.textContent = (suffix || '') + cur.toLocaleString();
    if (p < 1) requestAnimationFrame(step); else el.dataset.v = to;
  }
  requestAnimationFrame(step);
}

// ---- 渲染：KPI ----
function renderTotals(t) {
  animateNum(document.getElementById('kQty'), t.today_qty, '');
  animateNum(document.getElementById('kAmt'), t.today_amount, '¥');
  animateNum(document.getElementById('kOrd'), t.today_orders, '');
  animateNum(document.getElementById('kStore'), t.store_count, '');
  document.getElementById('tq').textContent = t.today_qty.toLocaleString();
  document.getElementById('ta').textContent = '¥' + fmtMoney(t.today_amount);
}

// ---- 渲染：排行条 ----
function renderBars(el, rows, nameKey) {
  if (!rows.length) { el.innerHTML = '<div style="color:#64748b;font-size:11px;">暂无数据</div>'; return; }
  var max = Math.max.apply(null, rows.map(function(r){ return Number(r.qty) || 0; })) || 1;
  el.innerHTML = rows.map(function(r){
    var w = Math.round((Number(r.qty) || 0) / max * 100);
    return '<div class="barline">' +
      '<span class="name" title="' + r[nameKey] + '">' + r[nameKey] + '</span>' +
      '<span class="track"><span class="fill" style="width:' + w + '%"></span></span>' +
      '<span class="amt">' + r.qty + '件 · ¥' + fmtMoney(r.amount) + '</span>' +
      '</div>';
  }).join('');
}

// ---- 渲染：地图 ----
function renderMap(provinceDist) {
  var svg = document.getElementById('map');
  var html = '';

  // 网格
  for (var i = 1; i < 7; i++) {
    var x = i * 620 / 7;
    var y = i * 420 / 7;
    html += '<line x1="' + x + '" y1="0" x2="' + x + '" y2="420" stroke="#13203a"/>';
    html += '<line x1="0" y1="' + y + '" x2="620" y2="' + y + '" stroke="#13203a"/>';
  }
  // 大区标注
  REGIONS.forEach(function(r){ html += '<text x="' + r[1] + '" y="' + r[2] + '" fill="#334155">' + r[0] + '</text>'; });

  // 各省级销量映射（归一化后的省名 -> 数量）
  var dist = {};
  provinceDist.forEach(function(p){ dist[normProvince(p.province)] = Number(p.qty) || 0; });
  var maxQ = Math.max.apply(null, Object.keys(dist).map(function(k){ return dist[k]; }).concat([0])) || 1;

  Object.keys(PROVINCES).forEach(function(name){
    var xy = PROVINCES[name];
    var q = dist[name] || 0;
    var r = q > 0 ? 5 + Math.round(q / maxQ * 9) : 3.5;
    var cls = flashing[name] ? ' class="pdot flash"' : ' class="pdot"';
    var on = ' onclick="openDrill(\'' + name + '\')"';
    html += '<circle' + cls + on + ' cx="' + xy[0] + '" cy="' + xy[1] + '" r="' + r + '" data-p="' + name + '">' +
            '<title>' + name + ' · ' + q + ' 件</title></circle>';
    // 闪烁环
    if (flashing[name]) {
      html += '<circle class="ring" cx="' + xy[0] + '" cy="' + xy[1] + '" r="' + (r+2) + '"/>';
    }
    html += '<text x="' + (xy[0]+7) + '" y="' + (xy[1]-6) + '">' + name + '</text>';
  });

  svg.innerHTML = html;
}

// ---- 下钻：展示某省下的市/区县 ----
var currentStores = [];
function openDrill(province) {
  // 从门店排行里聚合该省下的“市/区县”
  var rows = currentStores.filter(function(s){ return normProvince(s.province) === province; });
  document.getElementById('drillTitle').textContent = province + ' · 下钻';
  var body = document.getElementById('drillBody');
  if (!rows.length) {
    body.innerHTML = '<div style="color:#64748b;font-size:11px;">该省今日暂无销售</div>';
  } else {
    // 按“市-区县”聚合
    var m = {};
    rows.forEach(function(s){
      var key = (s.city || '—') + ' ' + (s.district || '');
      if (!m[key]) m[key] = { qty: 0, amount: 0 };
      m[key].qty += Number(s.qty) || 0;
      m[key].amount += Number(s.amount) || 0;
    });
    body.innerHTML = Object.keys(m).map(function(k){
      return '<div class="line">' + k + '　' + m[k].qty + '件 · ¥' + fmtMoney(m[k].amount) + '</div>';
    }).join('');
  }
  document.getElementById('drill').style.display = 'block';
}
function closeDrill() { document.getElementById('drill').style.display = 'none'; }

// ---- 渲染：底部流水 ----
function renderTicker(recent) {
  var el = document.getElementById('ticker');
  if (!recent.length) { el.innerHTML = '<span class="it">暂无销售流水</span>'; return; }
  var half = recent.map(function(r){
    var t = (r.created_at || '').slice(11, 19);
    return '<span class="it">📈 <b>' + r.store_name + '</b> ' + r.total_qty + ' 件 · ¥' + fmtMoney(r.total_amount) + ' · ' + t + '</span>';
  }).join('');
  el.innerHTML = half + half; // 复制一份实现无缝循环
}

// ---- 闪点检测：对比 lastSeenId，标记新订单所在省份 ----
function detectFlash(data) {
  if (lastSeenId === 0) { lastSeenId = Number(data.last_order_id) || 0; return; }
  var newId = Number(data.last_order_id) || 0;
  if (newId <= lastSeenId) { lastSeenId = newId; return; }
  // 找出新增的订单
  data.recent.forEach(function(r){
    if (Number(r.id) > lastSeenId) flashing[normProvince(r.province)] = true;
  });
  lastSeenId = newId;
  // 2.5 秒后清除闪烁
  setTimeout(function(){ flashing = {}; }, 2500);
}

// ---- 拉取并渲染 ----
function fetchData() {
  fetch('api_screen_data.php')
    .then(function(res){ return res.json(); })
    .then(function(json){
      if (json.code !== 0) return;
      var d = json.data;
      detectFlash(d);
      renderTotals(d.totals);
      currentStores = d.stores_rank;
      renderBars(document.getElementById('storeRank'), d.stores_rank, 'name');
      renderBars(document.getElementById('productRank'), d.products_rank, 'name');
      renderMap(d.province_dist);
      renderTicker(d.recent);
    })
    .catch(function(){ /* 网络异常静默，等待下一轮 */ });
}

// ---- 时钟 ----
function tickClock() {
  var n = new Date();
  var p = function(x){ return x < 10 ? '0' + x : x; };
  document.getElementById('clock').textContent =
    n.getFullYear() + '-' + p(n.getMonth()+1) + '-' + p(n.getDate()) + ' ' + p(n.getHours()) + ':' + p(n.getMinutes()) + ':' + p(n.getSeconds());
}

// ---- 启动 ----
fetchData();               // 首次加载
setInterval(fetchData, 5000);  // 每 4 秒刷新
tickClock();
setInterval(tickClock, 1000);  // 每秒刷新时钟
</script>
</body>
</html>


<?php
/**
 * 博翔零售快速报销售系统
 * 文件：erp.php
 * 博翔软件 · 2026
 *
 * ERP 对接网关（通用 HTTP JSON + HMAC-SHA256 签名适配器）。
 * 对接配置存 erp_connector.api_config（JSON）：
 *   base_url / app_key / app_secret / sale_path / return_path / product_path
 * 所有方法均为“尽力而为”：失败只记录日志、不回滚业务，避免影响门店上报。
 */
require_once __DIR__ . '/db.php';

/** 读取租户 ERP 连接配置；未启用或无配置返回 null */
function erp_get_connector(int $tenantId): ?array {
    $st = db()->prepare('SELECT * FROM erp_connector WHERE tenant_id = ? AND enabled = 1 LIMIT 1');
    $st->execute([$tenantId]);
    $row = $st->fetch();
    if (!$row) {
        return null;
    }
    $row['api_config'] = json_decode((string)($row['api_config'] ?? ''), true) ?: [];
    return $row;
}

/** 写一条同步日志 */
function erp_log(int $tenantId, string $bizType, int $bizId, string $direction, string $status, string $detail = ''): void {
    db()->prepare('INSERT INTO erp_sync_log (tenant_id, biz_type, biz_id, direction, status, detail) VALUES (?,?,?,?,?,?)')
        ->execute([$tenantId, $bizType, $bizId, $direction, $status, substr($detail, 0, 2000)]);
}

/** HMAC-SHA256 签名：参数按 key 升序拼接后加密 */
function erp_sign(array $params, string $secret): string {
    ksort($params);
    $str = '';
    foreach ($params as $k => $v) {
        $str .= $k . '=' . $v . '&';
    }
    return strtoupper(hash_hmac('sha256', rtrim($str, '&'), $secret));
}

/** 通用 POST JSON 请求（带 appKey/timestamp/nonce/sign 头） */
function erp_http_post(string $baseUrl, string $path, array $data, string $appKey, string $appSecret): array {
    $timestamp = (string)time();
    $nonce = bin2hex(random_bytes(8));
    $body = json_encode($data, JSON_UNESCAPED_UNICODE);
    $sign = erp_sign(array_merge($data, ['timestamp' => $timestamp, 'nonce' => $nonce]), $appSecret);
    $url = rtrim($baseUrl, '/') . '/' . ltrim($path, '/');
    $ch = curl_init($url);
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_POSTFIELDS => $body,
        CURLOPT_HTTPHEADER => [
            'Content-Type: application/json',
            'X-App-Key: ' . $appKey,
            'X-Timestamp: ' . $timestamp,
            'X-Nonce: ' . $nonce,
            'X-Sign: ' . $sign,
        ],
        CURLOPT_TIMEOUT => 10,
    ]);
    $res = curl_exec($ch);
    $err = curl_error($ch);
    curl_close($ch);
    if ($res === false) {
        throw new RuntimeException('ERP 请求失败：' . $err);
    }
    $j = json_decode($res, true);
    if (!is_array($j)) {
        throw new RuntimeException('ERP 返回非 JSON');
    }
    return $j;
}

/** 判断 ERP 返回是否成功（通用约定：code==0 或 success==true） */
function erp_is_success(array $resp): bool {
    return ($resp['code'] ?? null) == 0 || !empty($resp['success']);
}

/** 推送销售单到 ERP（尽力而为） */
function erp_push_sale_order(int $tenantId, int $orderId): void {
    try {
        $conn = erp_get_connector($tenantId);
        if (!$conn) {
            return;
        }
        $cfg = $conn['api_config'];
        $st = db()->prepare('SELECT * FROM sale_order WHERE id = ? AND tenant_id = ?');
        $st->execute([$orderId, $tenantId]);
        $order = $st->fetch();
        if (!$order) {
            return;
        }
        $st = db()->prepare('SELECT code FROM store WHERE id = ?');
        $st->execute([$order['store_id']]);
        $storeCode = (string)$st->fetchColumn();
        $st = db()->prepare('SELECT * FROM sale_order_item WHERE order_id = ?');
        $st->execute([$orderId]);
        $items = $st->fetchAll();

        $payload = [
            'order_no'    => $order['order_no'],
            'store_code'  => $storeCode,
            'biz_date'    => $order['biz_date'],
            'total_qty'   => (int)$order['total_qty'],
            'total_amount'=> (float)$order['total_amount'],
            'items'       => array_map(function ($it) {
                return ['barcode' => $it['barcode'], 'qty' => (int)$it['qty'], 'unit_price' => (float)$it['unit_price'], 'amount' => (float)$it['amount']];
            }, $items),
        ];
        $resp = erp_http_post($cfg['base_url'], $cfg['sale_path'] ?? '/api/sale/order', $payload, $cfg['app_key'] ?? '', $cfg['app_secret'] ?? '');
        $ok = erp_is_success($resp);
        erp_log($tenantId, 'sale_order', $orderId, 'push', $ok ? 'success' : 'fail', json_encode($resp, JSON_UNESCAPED_UNICODE));
        db()->prepare('UPDATE sale_order SET erp_sync_status = ? WHERE id = ?')->execute([$ok ? 'success' : 'fail', $orderId]);
        db()->prepare('UPDATE erp_connector SET last_sync_at = NOW() WHERE tenant_id = ?')->execute([$tenantId]);
    } catch (Exception $e) {
        erp_log($tenantId, 'sale_order', $orderId, 'push', 'error', $e->getMessage());
        db()->prepare('UPDATE sale_order SET erp_sync_status = ? WHERE id = ?')->execute(['error', $orderId]);
    }
}

/** 推送退货单到 ERP（尽力而为） */
function erp_push_return_order(int $tenantId, int $returnId): void {
    try {
        $conn = erp_get_connector($tenantId);
        if (!$conn) {
            return;
        }
        $cfg = $conn['api_config'];
        $st = db()->prepare('SELECT r.*, so.order_no AS source_order_no, s.code AS store_code FROM sale_return r JOIN sale_order so ON so.id = r.order_id JOIN store s ON s.id = r.store_id WHERE r.id = ? AND r.tenant_id = ?');
        $st->execute([$returnId, $tenantId]);
        $r = $st->fetch();
        if (!$r) {
            return;
        }
        $st = db()->prepare('SELECT * FROM sale_return_item WHERE return_id = ?');
        $st->execute([$returnId]);
        $items = $st->fetchAll();

        $payload = [
            'return_no'     => $r['return_no'],
            'source_order_no' => $r['source_order_no'],
            'store_code'    => $r['store_code'],
            'type'          => $r['type'],
            'reason'        => $r['reason'],
            'total_qty'     => (int)$r['total_qty'],
            'total_amount'  => (float)$r['total_amount'],
            'items'         => array_map(function ($it) {
                return ['barcode' => $it['barcode'], 'qty' => (int)$it['qty'], 'amount' => (float)$it['amount']];
            }, $items),
        ];
        $resp = erp_http_post($cfg['base_url'], $cfg['return_path'] ?? '/api/sale/return', $payload, $cfg['app_key'] ?? '', $cfg['app_secret'] ?? '');
        $ok = erp_is_success($resp);
        erp_log($tenantId, 'sale_return', $returnId, 'push', $ok ? 'success' : 'fail', json_encode($resp, JSON_UNESCAPED_UNICODE));
        db()->prepare('UPDATE sale_return SET erp_sync_status = ? WHERE id = ?')->execute([$ok ? 'success' : 'fail', $returnId]);
        db()->prepare('UPDATE erp_connector SET last_sync_at = NOW() WHERE tenant_id = ?')->execute([$tenantId]);
    } catch (Exception $e) {
        erp_log($tenantId, 'sale_return', $returnId, 'push', 'error', $e->getMessage());
        db()->prepare('UPDATE sale_return SET erp_sync_status = ? WHERE id = ?')->execute(['error', $returnId]);
    }
}

/** 从 ERP 按条码查询商品资料（返回归一化字段，失败返回 null） */
function erp_query_product(int $tenantId, string $barcode): ?array {
    $conn = erp_get_connector($tenantId);
    if (!$conn) {
        return null;
    }
    $cfg = $conn['api_config'];
    try {
        $resp = erp_http_post($cfg['base_url'], $cfg['product_path'] ?? '/api/product/query', ['barcode' => $barcode], $cfg['app_key'] ?? '', $cfg['app_secret'] ?? '');
        erp_log($tenantId, 'product', 0, 'pull', erp_is_success($resp) ? 'success' : 'fail', json_encode($resp, JSON_UNESCAPED_UNICODE));
        if (!erp_is_success($resp)) {
            return null;
        }
        $d = $resp['data'] ?? $resp;
        return [
            'code'         => (string)($d['code'] ?? $d['product_code'] ?? ''),
            'name'         => (string)($d['name'] ?? $d['product_name'] ?? ''),
            'color'        => (string)($d['color'] ?? $d['color_name'] ?? ''),
            'size'         => (string)($d['size'] ?? $d['size_name'] ?? ''),
            'retail_price' => (float)($d['retail_price'] ?? $d['price'] ?? 0),
            'barcode'      => (string)($d['barcode'] ?? $barcode),
            'image'        => (string)($d['image'] ?? $d['image_url'] ?? ''),
        ];
    } catch (Exception $e) {
        erp_log($tenantId, 'product', 0, 'pull', 'error', $e->getMessage());
        return null;
    }
}

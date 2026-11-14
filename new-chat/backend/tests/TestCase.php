<?php
/**
 * 博翔零售快速报销售系统
 * 文件：TestCase.php
 * 博翔软件 · 2026
 */
// 极简断言助手（无 PHPUnit，符合“不用 Composer”）
$GLOBALS['__pass'] = 0;
$GLOBALS['__fail'] = 0;

function assert_eq($expected, $actual, string $msg): void {
    if ($expected === $actual) {
        $GLOBALS['__pass']++;
        return;
    }
    $GLOBALS['__fail']++;
    fwrite(STDERR, "FAIL: {$msg}\n  expected: " . var_export($expected, true) . "\n  actual:   " . var_export($actual, true) . "\n");
}



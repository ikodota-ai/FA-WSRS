package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DemoShowcaseDb {

    public static final String TENANT_ID = "990424";
    public static final String PASSWORD_HASH = "$2y$05$Z2F12c0o8wwy7lK8ai2km.iE4ryonzsk383HjPWx1THH0hrIRd8p.";

    private final JdbcTemplate jdbcTemplate;

    public static Map<String, Object> row(Object... pairs) {
        if (pairs.length % 2 != 0) {
            throw new IllegalArgumentException("row requires key/value pairs");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return values;
    }

    public void insert(String table, Object id, Map<String, Object> values) {
        insertId(table, "id", id, values, false);
    }

    public void insertId(String table, String idColumn, Object id, Map<String, Object> values) {
        insertId(table, idColumn, id, values, false);
    }

    public void insertIgnoreId(String table, String idColumn, Object id, Map<String, Object> values) {
        insertId(table, idColumn, id, values, true);
    }

    private void insertId(String table, String idColumn, Object id, Map<String, Object> values, boolean ignore) {
        Map<String, Object> columns = new LinkedHashMap<>();
        if (id != null) {
            columns.put(idColumn, id);
        }
        columns.putAll(values);
        insertColumns(ignore ? "insert ignore into" : "insert into", table, columns);
    }

    public void insertIgnore(String table, Object id, Map<String, Object> values) {
        insertId(table, "id", id, values, true);
    }

    public int update(String sql, Object... args) {
        return jdbcTemplate.update(sql, args);
    }

    public Long queryLong(String sql, Object... args) {
        List<Long> values = jdbcTemplate.queryForList(sql, Long.class, args);
        return values.isEmpty() ? null : values.get(0);
    }

    public Integer queryInt(String sql, Object... args) {
        List<Integer> values = jdbcTemplate.queryForList(sql, Integer.class, args);
        return values.isEmpty() ? null : values.get(0);
    }

    public String queryForString(String sql, Object... args) {
        List<String> values = jdbcTemplate.queryForList(sql, String.class, args);
        return values.isEmpty() ? null : values.get(0);
    }

    public List<Long> queryLongs(String sql, Object... args) {
        return jdbcTemplate.queryForList(sql, Long.class, args);
    }

    private void insertColumns(String action, String table, Map<String, Object> columns) {
        String sql = buildInsert(action, table, columns);
        jdbcTemplate.update(sql, columns.values().toArray());
    }

    private String buildInsert(String action, String table, Map<String, Object> columns) {
        List<String> names = new ArrayList<>();
        List<String> placeholders = new ArrayList<>();
        columns.keySet().forEach(name -> {
            names.add("`" + name + "`");
            placeholders.add("?");
        });
        return action + " `" + table + "` (" + String.join(",", names) + ") values ("
            + String.join(",", placeholders) + ")";
    }
}

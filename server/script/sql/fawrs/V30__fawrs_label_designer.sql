alter table qrcode_print_template
    add column design_json mediumtext null comment '可视化标签布局JSON' after show_fields;

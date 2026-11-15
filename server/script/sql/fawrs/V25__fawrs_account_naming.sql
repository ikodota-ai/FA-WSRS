-- M15 账号命名规则：商家编号与老板登录账号分离；存量 username 保持 NULL，继续用原商家编码登录
ALTER TABLE merchant ADD COLUMN username varchar(80) DEFAULT NULL COMMENT '商家老板登录账号（新账号=前缀@m商家编号）' AFTER code;
CREATE UNIQUE INDEX uk_merchant_username ON merchant (username);

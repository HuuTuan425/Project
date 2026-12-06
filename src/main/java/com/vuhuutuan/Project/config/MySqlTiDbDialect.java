package com.vuhuutuan.Project.config;

import org.hibernate.dialect.MySQLDialect;
import org.hibernate.dialect.RowLockStrategy;
import org.hibernate.dialect.lock.internal.MySQLLockingSupport;
import org.hibernate.dialect.lock.spi.LockingSupport;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;

/**
 * Dialect MySQL dùng được cho cả MySQL 8 và TiDB.
 * Hibernate mặc định sinh "for update of <bí danh>", TiDB không hỗ trợ cú pháp này
 * (báo "Table 'po1_0' doesn't exist"). Dialect này chỉ sinh "for update".
 */
public class MySqlTiDbDialect extends MySQLDialect {

    private static final LockingSupport LOCKING_SUPPORT = new MySQLLockingSupport() {
        @Override
        public RowLockStrategy getWriteRowLockStrategy() {
            return RowLockStrategy.NONE;
        }
    };

    public MySqlTiDbDialect() {
        super();
    }

    public MySqlTiDbDialect(DialectResolutionInfo info) {
        super(info);
    }

    @Override
    public LockingSupport getLockingSupport() {
        return LOCKING_SUPPORT;
    }

    @Override
    protected boolean supportsAliasLocks() {
        return false;
    }
}

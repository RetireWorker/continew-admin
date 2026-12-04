/*
 * Copyright (c) 2022-present Charles7c Authors. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package top.continew.admin.goview.support;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import top.continew.admin.goview.exception.GoviewDataSourceConfigException;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;

import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GoView 外部数据源连接池注册表
 *
 * <p>
 * 按数据源 ID 懒加载 Hikari 连接池；配置指纹变化时替换旧池，数据源增删改后显式失效，
 * 应用关闭时统一关闭。不使用 ThreadLocal 切库，调用方显式持有对应池。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Component
public class GoviewDataSourcePoolRegistry {

    private static final long CONNECTION_TIMEOUT_MS = 5000;
    private static final long IDLE_TIMEOUT_MS = 60000;
    private static final long MAX_LIFETIME_MS = 1800000;
    private static final long VALIDATION_TIMEOUT_MS = 5000;

    private final Map<Long, PoolEntry> pools = new ConcurrentHashMap<>();

    /**
     * 获取或创建数据源连接池。
     *
     * @param dataSource 数据源
     * @return 连接池
     */
    public HikariDataSource getOrCreate(GoviewDataSourceDO dataSource) {
        Long id = dataSource.getId();
        String fingerprint = this.fingerprint(dataSource);
        PoolEntry existing = pools.get(id);
        if (existing != null && existing.fingerprint().equals(fingerprint)) {
            return existing.dataSource();
        }
        synchronized (this) {
            existing = pools.get(id);
            if (existing != null && existing.fingerprint().equals(fingerprint)) {
                return existing.dataSource();
            }
            HikariDataSource created = this.create(dataSource, dataSource.getPoolSize(),
                CONNECTION_TIMEOUT_MS, false);
            pools.put(id, new PoolEntry(fingerprint, created));
            if (existing != null) {
                closeQuietly(existing.dataSource());
            }
            return created;
        }
    }

    /**
     * 创建独立连接池，供测试连接等一次性场景使用。
     *
     * @param dataSource     数据源
     * @param timeoutMillis  连接超时（毫秒）
     * @return 连接池
     */
    public HikariDataSource createStandalone(GoviewDataSourceDO dataSource, long timeoutMillis) {
        return this.create(dataSource, 1, timeoutMillis, true);
    }

    /**
     * 失效并关闭指定数据源的连接池。
     *
     * @param id 数据源 ID
     */
    public void evict(Long id) {
        PoolEntry entry = pools.remove(id);
        if (entry != null) {
            closeQuietly(entry.dataSource());
        }
    }

    /**
     * 关闭全部连接池。
     */
    @PreDestroy
    public void destroy() {
        pools.values().forEach(entry -> closeQuietly(entry.dataSource()));
        pools.clear();
    }

    private HikariDataSource create(GoviewDataSourceDO dataSource, int maxPoolSize,
        long timeoutMillis, boolean standalone) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("goview-ds-" + dataSource.getId() + (standalone ? "-test" : ""));
        config.setDriverClassName(dataSource.getDbType().getDriverClassName());
        config.setJdbcUrl(dataSource.getJdbcUrl());
        config.setUsername(dataSource.getUsername());
        config.setPassword(dataSource.getPassword());
        config.setMaximumPoolSize(Math.max(maxPoolSize, 1));
        config.setMinimumIdle(0);
        config.setConnectionTimeout(timeoutMillis);
        config.setValidationTimeout(Math.min(timeoutMillis, VALIDATION_TIMEOUT_MS));
        config.setIdleTimeout(IDLE_TIMEOUT_MS);
        config.setMaxLifetime(MAX_LIFETIME_MS);
        config.setReadOnly(true);
        // 建池不预连，首次取连接时才校验网络与账号
        config.setInitializationFailTimeout(-1);
        try {
            return new HikariDataSource(config);
        } catch (RuntimeException e) {
            throw new GoviewDataSourceConfigException("数据源驱动加载失败，请检查库型与驱动依赖", e);
        }
    }

    private String fingerprint(GoviewDataSourceDO dataSource) {
        return dataSource.getDbType() + "|" + dataSource.getJdbcUrl() + "|" + dataSource
            .getUsername() + "|" + dataSource.getPassword() + "|" + dataSource.getPoolSize();
    }

    private static void closeQuietly(HikariDataSource dataSource) {
        try {
            dataSource.close();
        } catch (RuntimeException e) {
            log.warn("关闭 GoView 数据源连接池失败：poolName={}", dataSource.getPoolName(), e);
        }
    }

    /**
     * 连接池条目
     *
     * @param fingerprint 配置指纹
     * @param dataSource  连接池
     */
    private record PoolEntry(String fingerprint, HikariDataSource dataSource) {
    }
}

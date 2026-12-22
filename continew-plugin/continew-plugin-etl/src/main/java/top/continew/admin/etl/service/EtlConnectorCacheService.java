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

package top.continew.admin.etl.service;

import top.continew.admin.etl.model.entity.EtlConnectorCacheDO;

import java.util.List;

/**
 * ETL 连接器规则缓存业务接口
 *
 * <p>
 * 提供连接器可选规则的缓存读写能力，减少对 SeaTunnel 引擎的重复调用。 缓存命中时直接返回库中 JSON，未命中或过期时回源引擎并写入缓存。
 * </p>
 *
 * @author continew
 * @since 2026/7/22
 */
public interface EtlConnectorCacheService {

    /**
     * 查询全部连接器规则缓存记录
     *
     * <p>
     * 供连接器管理页展示缓存状态（参数数量、版本标识、过期时间），不触发引擎调用。
     * </p>
     *
     * @return 缓存记录列表
     */
    List<EtlConnectorCacheDO> listCached();

    /**
     * 获取连接器规则（优先查缓存，未命中调引擎并写入缓存）
     *
     * @param pluginType 插件类型（source/sink）
     * @param pluginName 插件名称
     * @return 选项规则 JSON 字符串
     */
    String getCachedRules(String pluginType, String pluginName);

    /**
     * 获取连接器规则的版本标签
     *
     * @param pluginType 插件类型（source/sink）
     * @param pluginName 插件名称
     * @return 版本标签，不存在时返回空字符串
     */
    String getVersionTag(String pluginType, String pluginName);

    /**
     * 强制刷新缓存，删除旧缓存后重新查引擎写入
     *
     * @param pluginType 插件类型（source/sink）
     * @param pluginName 插件名称
     */
    void refreshCache(String pluginType, String pluginName);

    /**
     * 清理过期缓存，删除 expire_time 早于当前时间的记录
     */
    void clearExpiredCache();
}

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

package top.continew.admin.etl.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.client.SeaTunnelEngineClient;
import top.continew.admin.etl.config.EtlPluginProperties;
import top.continew.admin.etl.mapper.EtlConnectorCacheMapper;
import top.continew.admin.etl.model.entity.EtlConnectorCacheDO;
import top.continew.admin.etl.service.EtlConnectorCacheService;
import top.continew.starter.core.exception.BadRequestException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * ETL 连接器规则缓存业务实现
 *
 * <p>
 * 缓存策略：查询时优先读 etl_connector_cache 表，未过期（expire_time &gt; now）直接返回 option_rule_json； 过期或不存在则回源 SeaTunnel 引擎或加载内置默认规则。
 * 每天凌晨 3 点定时清理过期记录。
 * </p>
 *
 * @author continew
 * @since 2026/7/22
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnEnabledEtl
public class EtlConnectorCacheServiceImpl implements EtlConnectorCacheService {

    private final EtlConnectorCacheMapper baseMapper;
    private final SeaTunnelEngineClient seaTunnelClient;
    private final EtlPluginProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public String getCachedRules(String pluginType, String pluginName) {
        // 先查缓存：plugin_type + plugin_name 命中且未过期
        EtlConnectorCacheDO cache =
            baseMapper.selectOne(Wrappers.lambdaQuery(EtlConnectorCacheDO.class)
                .eq(EtlConnectorCacheDO::getPluginType, pluginType)
                .eq(EtlConnectorCacheDO::getPluginName, pluginName)
                .last("LIMIT 1"));
        if (cache != null && cache.getExpireTime() != null && cache.getExpireTime()
            .isAfter(LocalDateTime.now()) && StrUtil.isNotBlank(cache.getOptionRuleJson())) {
            log.debug("连接器规则缓存命中：{}/{}", pluginType, pluginName);
            return cache.getOptionRuleJson();
        }
        // 缓存未命中或已过期，回源引擎查询
        log.info("连接器规则缓存未命中，回源引擎查询：{}/{}", pluginType, pluginName);
        return fetchAndCache(pluginType, pluginName);
    }

    @Override
    public List<EtlConnectorCacheDO> listCached() {
        return baseMapper.selectList(Wrappers.lambdaQuery(EtlConnectorCacheDO.class)
            .orderByAsc(EtlConnectorCacheDO::getPluginType)
            .orderByAsc(EtlConnectorCacheDO::getPluginName));
    }

    @Override
    public String getVersionTag(String pluginType, String pluginName) {
        EtlConnectorCacheDO cache =
            baseMapper.selectOne(Wrappers.lambdaQuery(EtlConnectorCacheDO.class)
                .eq(EtlConnectorCacheDO::getPluginType, pluginType)
                .eq(EtlConnectorCacheDO::getPluginName, pluginName)
                .last("LIMIT 1"));
        if (cache != null && StrUtil.isNotBlank(cache.getVersionTag())) {
            return cache.getVersionTag();
        }
        return "";
    }

    @Override
    public void refreshCache(String pluginType, String pluginName) {
        // 删除旧缓存
        baseMapper.delete(Wrappers.lambdaQuery(EtlConnectorCacheDO.class)
            .eq(EtlConnectorCacheDO::getPluginType, pluginType)
            .eq(EtlConnectorCacheDO::getPluginName, pluginName));
        log.info("已清除连接器规则缓存：{}/{}，重新回源写入", pluginType, pluginName);
        fetchAndCache(pluginType, pluginName);
    }

    @Override
    @Scheduled(cron = "0 0 3 * * ?")
    public void clearExpiredCache() {
        int deleted = baseMapper.delete(Wrappers.lambdaQuery(EtlConnectorCacheDO.class)
            .lt(EtlConnectorCacheDO::getExpireTime, LocalDateTime.now()));
        if (deleted > 0) {
            log.info("清理过期连接器规则缓存：{} 条", deleted);
        }
    }

    /**
     * 回源引擎查询规则并写入缓存表
     *
     * @param pluginType 插件类型（source/sink）
     * @param pluginName 连接器名称
     * @return 选项规则 JSON 字符串
     */
    private String fetchAndCache(String pluginType, String pluginName) {
        try {
            Map<String, Object> rules = seaTunnelClient.queryOptionRules(pluginType, pluginName);
            if (rules == null) {
                log.warn("SeaTunnel 引擎未返回连接器规则：{}/{}，使用内置默认规则", pluginType, pluginName);
                return DefaultConnectorRules.getOptionRulesJson(objectMapper, pluginType,
                    pluginName);
            }
            String ruleJson;
            try {
                ruleJson = objectMapper.writeValueAsString(rules);
            } catch (JacksonException e) {
                throw new BadRequestException("序列化连接器规则失败：" + e.getMessage());
            }
            // 提取版本标识
            String versionTag = (String) rules.getOrDefault("version", "");
            // 写入缓存（先删后插，避免唯一约束冲突）
            baseMapper.delete(Wrappers.lambdaQuery(EtlConnectorCacheDO.class)
                .eq(EtlConnectorCacheDO::getPluginType, pluginType)
                .eq(EtlConnectorCacheDO::getPluginName, pluginName));
            EtlConnectorCacheDO cacheDO = new EtlConnectorCacheDO();
            cacheDO.setPluginType(pluginType);
            cacheDO.setPluginName(pluginName);
            cacheDO.setOptionRuleJson(ruleJson);
            cacheDO.setVersionTag(versionTag);
            cacheDO.setExpireTime(
                LocalDateTime.now().plusHours(properties.getConnectorCache().getTtlHours()));
            baseMapper.insert(cacheDO);
            return ruleJson;
        } catch (RuntimeException e) {
            // SeaTunnel 引擎不可达（连接超时、网络异常等），降级到内置默认规则
            log.error("查询 SeaTunnel 引擎连接器规则失败：{}/{}, engineUrl={}，使用内置默认规则", pluginType, pluginName,
                properties
                    .getEngine()
                    .getBaseUrl(),
                e);
            return DefaultConnectorRules.getOptionRulesJson(objectMapper, pluginType, pluginName);
        }
    }

}

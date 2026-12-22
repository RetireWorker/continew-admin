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

package top.continew.admin.etl.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.hutool.core.util.StrUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.continew.admin.etl.annotation.ConditionalOnEnabledEtl;
import top.continew.admin.etl.enums.EtlWriteModeEnum;
import top.continew.admin.etl.model.entity.EtlConnectorCacheDO;
import top.continew.admin.etl.model.resp.EtlConfigTemplateResp;
import top.continew.admin.etl.model.resp.EtlConnectorInfoResp;
import top.continew.admin.etl.service.EtlConfigTemplateService;
import top.continew.admin.etl.service.EtlConnectorCacheService;
import top.continew.admin.etl.service.SeaTunnelConfigRenderService;
import top.continew.admin.etl.util.EtlConnectorUtils;
import top.continew.starter.core.exception.BadRequestException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ETL 连接器查询 API
 *
 * <p>
 * 透传 SeaTunnel 引擎的连接器规则查询接口，供前端动态渲染配置表单；
 * 同时提供连接器清单与规则缓存管理能力，供连接器管理页表格化浏览。
 * </p>
 *
 * @author continew
 * @since 2026/7/21
 */
@Slf4j
@Tag(name = "ETL 连接器查询 API")
@RestController
@ConditionalOnEnabledEtl
@RequiredArgsConstructor
@RequestMapping("/etl/connector")
public class EtlConnectorController {

    private final EtlConnectorCacheService connectorCacheService;
    private final EtlConfigTemplateService configTemplateService;
    private final SeaTunnelConfigRenderService renderService;
    private final ObjectMapper objectMapper;

    /**
     * 查询连接器类型
     *
     * @return 数据库类型、连接器类型及数据源绑定映射
     */
    @Operation(summary = "查询连接器类型", description = "查询支持的数据库与连接器类型，以及各连接器允许绑定的数据源类型")
    @SaCheckPermission("etl:connector:list")
    @GetMapping("/types")
    public Map<String, Object> queryTypes() {
        Map<String, Object> result = new HashMap<>();
        result.put("dbTypes", EtlConnectorUtils.dbTypes());
        result.put("jdbcDbTypes", EtlConnectorUtils.jdbcDbTypes());
        result.put("sourcePlugins", EtlConnectorUtils.plugins("source"));
        result.put("sinkPlugins", EtlConnectorUtils.plugins("sink"));
        result.put("transformPlugins", EtlConnectorUtils.plugins("transform"));
        // 连接器类型 → 允许绑定的数据源 dbType 列表（空列表表示无需绑定数据源），供前端下拉过滤
        result.put("connectorDatasourceTypes", EtlConnectorUtils.connectorDbTypeMapping());
        // 非 JDBC 连接器类型 → 扩展配置（ext_config_json）字段说明，供前端动态渲染数据源表单
        result.put("nonJdbcExtFields", EtlConnectorUtils.nonJdbcExtFields());
        return result;
    }

    /**
     * 查询连接器清单
     *
     * @param pluginType 连接器类型筛选（source/sink/transform），为空查询全部
     * @return 连接器清单
     */
    @Operation(summary = "查询连接器清单", description = "查询全部连接器及其规则缓存状态（参数数量、版本标识、缓存过期时间），不触发引擎调用")
    @Parameter(name = "pluginType", description = "连接器类型筛选（source/sink/transform），为空查询全部",
        example = "source", in = ParameterIn.QUERY)
    @SaCheckPermission("etl:connector:list")
    @GetMapping("/list")
    public List<EtlConnectorInfoResp> listConnectors(
        @RequestParam(required = false) String pluginType) {
        Map<String, EtlConnectorCacheDO> cacheMap = new HashMap<>();
        for (EtlConnectorCacheDO cache : connectorCacheService.listCached()) {
            cacheMap.put(cacheKey(cache.getPluginType(), cache.getPluginName()), cache);
        }
        List<EtlConnectorInfoResp> result = new ArrayList<>();
        EtlConnectorUtils.connectorCatalog().forEach((type, names) -> {
            if (StrUtil.isNotBlank(pluginType) && !type.equalsIgnoreCase(pluginType)) {
                return;
            }
            for (String name : names) {
                EtlConnectorInfoResp resp = new EtlConnectorInfoResp();
                resp.setPluginType(type);
                resp.setPluginName(name);
                EtlConnectorCacheDO cache = cacheMap.get(cacheKey(type, name));
                boolean cached = cache != null && cache.getExpireTime() != null && cache
                    .getExpireTime()
                    .isAfter(LocalDateTime.now());
                resp.setCached(cached);
                resp.setVersionTag(cache == null ? "" : cache.getVersionTag());
                resp.setExpireTime(cache == null ? null : cache.getExpireTime());
                resp.setRuleCount(cache == null ? null : countRules(cache.getOptionRuleJson()));
                result.add(resp);
            }
        });
        return result;
    }

    @Operation(summary = "刷新连接器规则缓存", description = "删除指定连接器的旧缓存并回源 SeaTunnel 引擎重新拉取规则")
    @Parameter(name = "pluginType", description = "连接器类型（source/sink）", example = "source",
        in = ParameterIn.QUERY)
    @Parameter(name = "pluginName", description = "连接器名称", example = "Jdbc", in = ParameterIn.QUERY)
    @SaCheckPermission("etl:connector:list")
    @PostMapping("/refresh")
    public void refreshCache(@RequestParam String pluginType, @RequestParam String pluginName) {
        connectorCacheService.refreshCache(pluginType, pluginName);
    }

    /**
     * 刷新全部连接器规则缓存
     *
     * @return 刷新成功的连接器数量
     */
    @Operation(summary = "刷新全部连接器规则缓存",
        description = "逐个回源 SeaTunnel 引擎重新拉取全部连接器规则；引擎不可达时较慢，请谨慎使用")
    @SaCheckPermission("etl:connector:list")
    @PostMapping("/refresh-all")
    public int refreshAll() {
        int count = 0;
        for (Map.Entry<String, List<String>> entry : EtlConnectorUtils.connectorCatalog()
            .entrySet()) {
            for (String pluginName : entry.getValue()) {
                try {
                    connectorCacheService.refreshCache(entry.getKey(), pluginName);
                    count++;
                } catch (Exception e) {
                    // 单个连接器刷新失败不影响其余连接器
                    log.warn("刷新连接器规则缓存失败：{}/{}，{}", entry.getKey(), pluginName, e.getMessage());
                }
            }
        }
        return count;
    }

    /**
     * 查询连接器规则
     *
     * @param pluginType 连接器类型（source/sink）
     * @param pluginName 连接器名称
     * @return 连接器规则
     */
    @Operation(summary = "查询连接器规则", description = "查询 SeaTunnel 连接器的可选规则（优先读缓存，未命中回源引擎）")
    @Parameter(name = "pluginType", description = "连接器类型（source/sink）", example = "source",
        in = ParameterIn.QUERY)
    @Parameter(name = "pluginName", description = "连接器名称", example = "Jdbc", in = ParameterIn.QUERY)
    @SaCheckPermission("etl:connector:list")
    @GetMapping("/rules")
    public Map<String, Object> queryOptionRules(@RequestParam String pluginType,
        @RequestParam String pluginName) {
        String ruleJson = connectorCacheService.getCachedRules(pluginType, pluginName);
        try {
            Map<String, Object> result =
                objectMapper.readValue(ruleJson, new TypeReference<Map<String, Object>>() {
                });
            // 从缓存表获取 versionTag 并补充到返回结构中
            String versionTag = connectorCacheService.getVersionTag(pluginType, pluginName);
            // 扁平化返回 structure: { optionRules: [...], versionTag: "..." }
            Object optionRules = result.get("optionRules");
            if (optionRules != null) {
                Map<String, Object> response = new HashMap<>();
                response.put("optionRules", optionRules);
                response.put("versionTag", versionTag);
                return response;
            }
            result.put("versionTag", versionTag);
            return result;
        } catch (Exception e) {
            throw new BadRequestException("解析连接器规则失败：" + e.getMessage());
        }
    }

    @Operation(summary = "查询配置模板列表", description = "查询预置的 SeaTunnel 配置模板（含元数据，前端按连接器类型过滤）")
    @SaCheckPermission("etl:connector:list")
    @GetMapping("/templates")
    public List<EtlConfigTemplateResp> queryTemplates() {
        return configTemplateService.listEnabled();
    }

    /**
     * 生成基础配置骨架
     *
     * @param sourceType 源连接器类型
     * @param sinkType   目标连接器类型
     * @param syncMode   同步模式（可选）
     * @param writeMode  写入方式（可选）
     * @return 含配置 JSON 的结果
     */
    @Operation(summary = "生成基础配置骨架", description = "根据连接器类型和写入方式自动生成 SeaTunnel 基础配置 JSON")
    @SaCheckPermission("etl:connector:list")
    @GetMapping("/generate-base-config")
    public Map<String, String> generateBaseConfig(@RequestParam String sourceType,
        @RequestParam String sinkType,
        @RequestParam(required = false) String syncMode,
        @RequestParam(required = false) String writeMode) {
        EtlWriteModeEnum writeModeEnum =
            writeMode != null && !writeMode.isBlank()
                ? EtlWriteModeEnum.valueOf(writeMode.toUpperCase())
                : null;
        String configJson =
            renderService.generateBaseConfig(sourceType, sinkType, syncMode, writeModeEnum);
        return Map.of("configJson", configJson);
    }

    /**
     * 构建缓存记录的定位键
     *
     * @param pluginType 连接器类型
     * @param pluginName 连接器名称
     * @return 定位键
     */
    private String cacheKey(String pluginType, String pluginName) {
        return pluginType + "/" + pluginName;
    }

    /**
     * 统计规则 JSON 中的可选参数数量
     *
     * @param optionRuleJson 规则 JSON 字符串
     * @return 参数数量，无法解析时返回 null
     */
    private Integer countRules(String optionRuleJson) {
        if (StrUtil.isBlank(optionRuleJson)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(optionRuleJson);
            JsonNode optionRules = root.get("optionRules");
            if (optionRules != null && optionRules.isArray()) {
                return optionRules.size();
            }
            return root.isArray() ? root.size() : null;
        } catch (Exception e) {
            log.warn("解析连接器规则缓存失败，无法统计参数数量：{}", e.getMessage());
            return null;
        }
    }
}

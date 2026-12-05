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

package top.continew.admin.goview.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.goview.auth.GoviewPrincipal;
import top.continew.admin.goview.auth.GoviewScope;
import top.continew.admin.goview.enums.GoviewCategoryBizTypeEnum;
import top.continew.admin.goview.exception.GoviewDataSourceConfigException;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewDataSourceMapper;
import top.continew.admin.goview.mapper.GoviewDatasetMapper;
import top.continew.admin.goview.model.entity.GoviewDataSourceDO;
import top.continew.admin.goview.model.entity.GoviewDatasetDO;
import top.continew.admin.goview.model.query.GoviewDatasetQuery;
import top.continew.admin.goview.model.req.GoviewDatasetParamReq;
import top.continew.admin.goview.model.req.GoviewDatasetReq;
import top.continew.admin.goview.model.req.GoviewDatasetUpdateReq;
import top.continew.admin.goview.model.resp.GoviewDatasetOptionResp;
import top.continew.admin.goview.model.resp.GoviewDatasetPreviewResp;
import top.continew.admin.goview.model.resp.GoviewDatasetResp;
import top.continew.admin.goview.service.GoviewCategoryService;
import top.continew.admin.goview.service.GoviewDatasetService;
import top.continew.admin.goview.support.GoviewDatasetExecutor;
import top.continew.admin.goview.support.GoviewDatasetParamUtils;
import top.continew.admin.goview.support.GoviewDatasetSqlValidator;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * GoView 数据集业务实现
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoviewDatasetServiceImpl implements GoviewDatasetService {

    private static final long MAX_PAGE_SIZE = 100;
    private static final String EMPTY_PARAMS_JSON = "[]";
    private static final int MAX_OPTION_LIMIT = 100;

    private final GoviewDatasetMapper baseMapper;
    private final GoviewDataSourceMapper dataSourceMapper;
    private final GoviewDatasetExecutor executor;
    private final GoviewCategoryService goviewCategoryService;

    @Override
    public Page<GoviewDatasetResp> page(GoviewDatasetQuery query, Long tenantId) {
        long current = Math.max(Objects.requireNonNullElse(query.getPage(), 1), 1);
        long size = Math.min(Math.max(Objects.requireNonNullElse(query.getSize(), 10), 1),
            MAX_PAGE_SIZE);
        String keywords = StrUtil.trim(query.getKeywords());
        IPage<GoviewDatasetDO> result = baseMapper.selectDatasetPage(new Page<>(current, size),
            tenantId, keywords, query.getDatasourceId(), query.getCategoryId());
        Page<GoviewDatasetResp> resp =
            new Page<>(result.getCurrent(), result.getSize(), result.getTotal());
        resp.setRecords(result.getRecords().stream().map(this::toResp).toList());
        return resp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(GoviewDatasetReq req, Long tenantId, Long userId) {
        this.getDataSource(req.getDatasourceId(), tenantId);
        this.checkCodeUnique(req.getCode(), tenantId, null);
        List<GoviewDatasetParamReq> params =
            req.getParams() == null ? List.of() : req.getParams();
        GoviewDatasetParamUtils.checkDefinitions(params);
        GoviewDatasetSqlValidator.validate(req.getSqlText(), GoviewDatasetParamUtils
            .names(params));
        GoviewDatasetDO dataset = new GoviewDatasetDO();
        dataset.setTenantId(tenantId);
        this.fill(dataset, req);
        dataset.setCategoryId(goviewCategoryService.resolveCategoryId(req.getCategoryId(),
            GoviewCategoryBizTypeEnum.DATASET, tenantId));
        dataset.setParamsJson(params.isEmpty() ? null : JSONUtil.toJsonStr(params));
        dataset.setCreateUser(userId);
        dataset.setCreateTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        dataset.setDeleted(0L);
        baseMapper.insert(dataset);
        return dataset.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(GoviewDatasetUpdateReq req, Long tenantId, Long userId) {
        this.getOwned(req.getId(), tenantId);
        this.getDataSource(req.getDatasourceId(), tenantId);
        this.checkCodeUnique(req.getCode(), tenantId, req.getId());
        List<GoviewDatasetParamReq> params =
            req.getParams() == null ? List.of() : req.getParams();
        GoviewDatasetParamUtils.checkDefinitions(params);
        GoviewDatasetSqlValidator.validate(req.getSqlText(), GoviewDatasetParamUtils
            .names(params));
        GoviewDatasetDO update = new GoviewDatasetDO();
        update.setId(req.getId());
        update.setTenantId(tenantId);
        this.fill(update, req);
        update.setParamsJson(params.isEmpty() ? EMPTY_PARAMS_JSON : JSONUtil.toJsonStr(params));
        update.setUpdateUser(userId);
        LocalDateTime now = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);
        update.setUpdateTime(now);
        Long categoryId = req.getCategoryId() == null || req.getCategoryId() == 0
            ? null
            : goviewCategoryService.resolveCategoryId(req.getCategoryId(),
                GoviewCategoryBizTypeEnum.DATASET, tenantId);
        int updated = baseMapper.updateById(update);
        if (updated == 0) {
            throw GoviewException.of(404, "数据集不存在");
        }
        if (req.getCategoryId() != null) {
            baseMapper.updateCategory(req.getId(), tenantId, categoryId, userId, now);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Long tenantId, Long userId) {
        this.getOwned(id, tenantId);
        int deleted = baseMapper.markDeleted(id, tenantId, userId, LocalDateTime
            .now(GlobalConstants.DEFAULT_ZONE_ID));
        if (deleted == 0) {
            throw GoviewException.of(404, "数据集不存在");
        }
    }

    @Override
    public GoviewDatasetPreviewResp preview(Long id, Map<String, Object> params, Long tenantId) {
        GoviewDatasetDO dataset = this.getOwned(id, tenantId);
        GoviewDataSourceDO dataSource = this.getDataSource(dataset.getDatasourceId(), tenantId);
        return executor.execute(dataSource, dataset, params == null ? Map.of() : params);
    }

    @Override
    public List<Map<String, Object>> executeRuntime(String code, Map<String, Object> params,
        GoviewPrincipal principal) {
        GoviewDatasetDO dataset = baseMapper.selectByCode(code, principal.tenantId());
        if (dataset == null) {
            log.warn("GoView 数据集不存在或不属于当前租户：code={}, tenantId={}", code, principal
                .tenantId());
            throw GoviewException.of(404, "数据集不存在");
        }
        if (!DisEnableStatusEnum.ENABLE.equals(dataset.getStatus())) {
            throw GoviewException.of(403, "数据集已停用");
        }
        GoviewDataSourceDO dataSource =
            dataSourceMapper.selectByIdAndTenant(dataset.getDatasourceId(), principal.tenantId());
        if (dataSource == null) {
            log.warn("GoView 数据集引用的数据源不存在：datasetId={}, dataSourceId={}", dataset
                .getId(), dataset.getDatasourceId());
            throw GoviewException.of(500, "数据集执行失败，请联系管理员");
        }
        if (!DisEnableStatusEnum.ENABLE.equals(dataSource.getStatus())) {
            throw GoviewException.of(403, "数据源已停用");
        }
        try {
            return executor.execute(dataSource, dataset, params == null ? Map.of() : params)
                .getRows();
        } catch (GoviewDataSourceConfigException e) {
            log.warn("GoView 数据集数据源配置不可用：datasetId={}", dataset.getId(), e);
            throw GoviewException.of(500, "数据集执行失败，请联系管理员");
        } catch (GoviewException e) {
            if (e.getHttpStatus() >= 400) {
                throw e;
            }
            throw GoviewException.of(500, e.getMessage());
        }
    }

    @Override
    public List<GoviewDatasetOptionResp> listOptions(String keyword, int limit,
        GoviewPrincipal principal) {
        if (principal.scope() != GoviewScope.DESIGN) {
            throw GoviewException.of(403, "当前令牌不支持查询数据集选项");
        }
        String trimmedKeyword = StrUtil.trim(keyword);
        int effectiveLimit = Math.min(Math.max(limit, 1), MAX_OPTION_LIMIT);
        List<GoviewDatasetDO> datasets = baseMapper.selectOptions(principal.tenantId(),
            DisEnableStatusEnum.ENABLE.getValue(), trimmedKeyword, effectiveLimit);
        return datasets.stream().map(dataset -> {
            GoviewDatasetOptionResp option = new GoviewDatasetOptionResp();
            option.setCode(dataset.getCode());
            option.setName(dataset.getName());
            option.setMaxRows(dataset.getMaxRows());
            try {
                option.setParams(GoviewDatasetParamUtils.parse(dataset.getParamsJson()));
            } catch (GoviewException e) {
                log.warn("GoView 数据集参数配置不合法：datasetCode={}", dataset.getCode());
                option.setParams(List.of());
            }
            return option;
        }).toList();
    }

    private void fill(GoviewDatasetDO dataset, GoviewDatasetReq req) {
        dataset.setDatasourceId(req.getDatasourceId());
        dataset.setCode(req.getCode().trim());
        dataset.setName(req.getName().trim());
        dataset.setSqlText(req.getSqlText());
        dataset.setMaxRows(req.getMaxRows());
        dataset.setCacheSeconds(req.getCacheSeconds());
        dataset.setStatus(req.getStatus());
        dataset.setRemarks(req.getRemarks());
    }

    private void checkCodeUnique(String code, Long tenantId, Long excludeId) {
        if (baseMapper.countByCode(tenantId, code.trim(), excludeId) > 0) {
            throw GoviewException.business("数据集编码已存在");
        }
    }

    private GoviewDatasetDO getOwned(Long id, Long tenantId) {
        GoviewDatasetDO dataset = baseMapper.selectByIdAndTenant(id, tenantId);
        if (dataset == null) {
            log.warn("GoView 数据集不存在或不属于当前租户：datasetId={}, tenantId={}", id, tenantId);
            throw GoviewException.of(404, "数据集不存在");
        }
        return dataset;
    }

    private GoviewDataSourceDO getDataSource(Long id, Long tenantId) {
        GoviewDataSourceDO dataSource = dataSourceMapper.selectByIdAndTenant(id, tenantId);
        if (dataSource == null) {
            log.warn("GoView 数据源不存在或不属于当前租户：dataSourceId={}, tenantId={}", id, tenantId);
            throw GoviewException.of(404, "数据源不存在");
        }
        return dataSource;
    }

    private GoviewDatasetResp toResp(GoviewDatasetDO dataset) {
        GoviewDatasetResp resp = new GoviewDatasetResp();
        resp.setId(dataset.getId());
        resp.setCategoryId(dataset.getCategoryId() == null
            ? null
            : String.valueOf(dataset.getCategoryId()));
        resp.setDatasourceId(dataset.getDatasourceId());
        resp.setCode(dataset.getCode());
        resp.setName(dataset.getName());
        resp.setSqlText(dataset.getSqlText());
        try {
            resp.setParams(GoviewDatasetParamUtils.parse(dataset.getParamsJson()));
        } catch (GoviewException e) {
            log.warn("GoView 数据集参数配置不合法：datasetId={}", dataset.getId());
            resp.setParams(List.of());
        }
        resp.setMaxRows(dataset.getMaxRows());
        resp.setCacheSeconds(dataset.getCacheSeconds());
        resp.setStatus(dataset.getStatus());
        resp.setRemarks(dataset.getRemarks());
        resp.setCreateTime(dataset.getCreateTime());
        resp.setUpdateTime(dataset.getUpdateTime());
        return resp;
    }
}

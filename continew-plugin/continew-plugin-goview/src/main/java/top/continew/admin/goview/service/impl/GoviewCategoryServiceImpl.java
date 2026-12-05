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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.goview.enums.GoviewCategoryBizTypeEnum;
import top.continew.admin.goview.exception.GoviewException;
import top.continew.admin.goview.mapper.GoviewCategoryMapper;
import top.continew.admin.goview.mapper.GoviewDatasetMapper;
import top.continew.admin.goview.mapper.GoviewProjectMapper;
import top.continew.admin.goview.model.entity.GoviewCategoryDO;
import top.continew.admin.goview.model.req.GoviewCategoryCreateReq;
import top.continew.admin.goview.model.req.GoviewCategoryUpdateReq;
import top.continew.admin.goview.model.resp.GoviewCategoryNodeResp;
import top.continew.admin.goview.service.GoviewCategoryService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * GoView 报表与数据集分类业务实现
 *
 * @author wyf
 * @since 5.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoviewCategoryServiceImpl implements GoviewCategoryService {

    private static final long ROOT_ID = 0L;
    private static final int NAME_MAX_LENGTH = 100;

    private final GoviewCategoryMapper baseMapper;
    private final GoviewProjectMapper projectMapper;
    private final GoviewDatasetMapper datasetMapper;

    @Override
    public List<GoviewCategoryNodeResp> tree(String bizType, Long tenantId) {
        GoviewCategoryBizTypeEnum type = GoviewCategoryBizTypeEnum.ofOrThrow(bizType);
        List<GoviewCategoryDO> categories =
            baseMapper.selectByBizType(tenantId, type.getValue());
        return this.assemble(categories);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(GoviewCategoryCreateReq req, Long tenantId, Long userId) {
        GoviewCategoryBizTypeEnum type = GoviewCategoryBizTypeEnum.ofOrThrow(req.getBizType());
        String name = this.normalizeName(req.getName());
        long parentId = req.getParentId() == null ? ROOT_ID : req.getParentId();
        this.checkParent(parentId, type, tenantId);
        this.checkNameUnique(tenantId, type, parentId, name, null);
        GoviewCategoryDO category = new GoviewCategoryDO();
        category.setTenantId(tenantId);
        category.setBizType(type);
        category.setParentId(parentId);
        category.setName(name);
        category.setSort(req.getSort() == null ? 0 : req.getSort());
        category.setCreateUser(userId);
        category.setCreateTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        category.setDeleted(0L);
        try {
            baseMapper.insert(category);
        } catch (DuplicateKeyException e) {
            throw GoviewException.of(409, "同级分类名称已存在");
        }
        return category.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, GoviewCategoryUpdateReq req, Long tenantId, Long userId) {
        GoviewCategoryDO category = this.getOwned(id, tenantId);
        long currentParentId = category.getParentId() == null ? ROOT_ID : category.getParentId();
        long parentId = req.getParentId() == null ? currentParentId : req.getParentId();
        String name = req.getName() == null || req.getName().isBlank()
            ? category.getName()
            : this.normalizeName(req.getName());
        int sort = req.getSort() == null
            ? Objects.requireNonNullElse(category.getSort(), 0)
            : req.getSort();
        if (req.getParentId() != null) {
            List<GoviewCategoryDO> categories =
                baseMapper.selectByBizType(tenantId, category.getBizType().getValue());
            this.checkMoveTarget(id, parentId, categories);
        }
        this.checkNameUnique(tenantId, category.getBizType(), parentId, name, id);
        try {
            int updated = baseMapper.updateInfo(id, tenantId, parentId, name, sort, userId,
                LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
            if (updated == 0) {
                throw GoviewException.of(404, "分类不存在");
            }
        } catch (DuplicateKeyException e) {
            throw GoviewException.of(409, "同级分类名称已存在");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Long tenantId, Long userId) {
        GoviewCategoryDO category = this.getOwned(id, tenantId);
        if (baseMapper.countByParent(tenantId, id) > 0) {
            throw GoviewException.of(409, "请先删除该分类下的子分类");
        }
        long references = category.getBizType() == GoviewCategoryBizTypeEnum.REPORT
            ? projectMapper.countByCategory(tenantId, id)
            : datasetMapper.countByCategory(tenantId, id);
        if (references > 0) {
            String objectName = category.getBizType() == GoviewCategoryBizTypeEnum.REPORT
                ? "报表"
                : "数据集";
            throw GoviewException.of(409, "该分类下仍有%s，无法删除".formatted(objectName));
        }
        int deleted = baseMapper.markDeleted(id, tenantId, userId,
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        if (deleted == 0) {
            throw GoviewException.of(404, "分类不存在");
        }
    }

    @Override
    public Long resolveCategoryId(Long categoryId, GoviewCategoryBizTypeEnum bizType,
        Long tenantId) {
        if (categoryId == null || categoryId == ROOT_ID) {
            return null;
        }
        GoviewCategoryDO category = baseMapper.selectByIdAndTenant(categoryId, tenantId);
        if (category == null || category.getBizType() != bizType) {
            log.warn("GoView 分类不存在或类型不匹配：categoryId={}, bizType={}, tenantId={}", categoryId,
                bizType.getValue(), tenantId);
            throw GoviewException.of(404, "分类不存在");
        }
        return categoryId;
    }

    private List<GoviewCategoryNodeResp> assemble(List<GoviewCategoryDO> categories) {
        List<GoviewCategoryDO> sorted = categories.stream()
            .sorted(Comparator.comparing(GoviewCategoryDO::getSort,
                Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(GoviewCategoryDO::getId))
            .toList();
        Map<Long, GoviewCategoryNodeResp> nodes = new LinkedHashMap<>();
        for (GoviewCategoryDO category : sorted) {
            nodes.put(category.getId(), this.toNode(category));
        }
        List<GoviewCategoryNodeResp> roots = new ArrayList<>();
        for (GoviewCategoryDO category : sorted) {
            GoviewCategoryNodeResp node = nodes.get(category.getId());
            Long parentId = category.getParentId();
            GoviewCategoryNodeResp parent = parentId == null ? null : nodes.get(parentId);
            if (parentId == null || parentId == ROOT_ID || parent == null) {
                roots.add(node);
            } else {
                parent.getChildren().add(node);
            }
        }
        return roots;
    }

    private void checkParent(long parentId, GoviewCategoryBizTypeEnum type, Long tenantId) {
        if (parentId == ROOT_ID) {
            return;
        }
        GoviewCategoryDO parent = baseMapper.selectByIdAndTenant(parentId, tenantId);
        if (parent == null || parent.getBizType() != type) {
            throw GoviewException.of(404, "父分类不存在");
        }
    }

    private void checkMoveTarget(Long id, long parentId, List<GoviewCategoryDO> categories) {
        if (parentId == ROOT_ID) {
            return;
        }
        Map<Long, GoviewCategoryDO> byId = new HashMap<>();
        for (GoviewCategoryDO category : categories) {
            byId.put(category.getId(), category);
        }
        Set<Long> visited = new HashSet<>();
        Long cursor = parentId;
        while (cursor != null && cursor != ROOT_ID) {
            if (cursor.equals(id)) {
                throw GoviewException.of(409, "不能移动到自身或其子分类下");
            }
            if (!visited.add(cursor)) {
                throw GoviewException.of(409, "分类层级存在循环");
            }
            GoviewCategoryDO parent = byId.get(cursor);
            if (parent == null) {
                throw GoviewException.of(404, "父分类不存在");
            }
            cursor = parent.getParentId();
        }
    }

    private void checkNameUnique(Long tenantId, GoviewCategoryBizTypeEnum type, long parentId,
        String name, Long excludeId) {
        if (baseMapper.countByName(tenantId, type.getValue(), parentId, name, excludeId) > 0) {
            throw GoviewException.of(409, "同级分类名称已存在");
        }
    }

    private String normalizeName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            throw GoviewException.of(400, "分类名称不能为空");
        }
        if (trimmed.length() > NAME_MAX_LENGTH) {
            throw GoviewException.of(400, "分类名称长度不能超过 %d 个字符".formatted(NAME_MAX_LENGTH));
        }
        return trimmed;
    }

    private GoviewCategoryDO getOwned(Long id, Long tenantId) {
        GoviewCategoryDO category = baseMapper.selectByIdAndTenant(id, tenantId);
        if (category == null) {
            log.warn("GoView 分类不存在或不属于当前租户：categoryId={}, tenantId={}", id, tenantId);
            throw GoviewException.of(404, "分类不存在");
        }
        return category;
    }

    private GoviewCategoryNodeResp toNode(GoviewCategoryDO category) {
        GoviewCategoryNodeResp node = new GoviewCategoryNodeResp();
        node.setId(String.valueOf(category.getId()));
        node.setBizType(category.getBizType() == null ? null : category.getBizType().getValue());
        node.setParentId(String.valueOf(category.getParentId() == null ? ROOT_ID : category
            .getParentId()));
        node.setName(category.getName());
        node.setSort(category.getSort());
        return node;
    }
}

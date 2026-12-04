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

package top.continew.admin.goview.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * GoView 外部数据源配置
 *
 * @author wyf
 * @since 5.0.0
 */
@Data
@ConfigurationProperties(prefix = "continew-starter.goview.datasource")
public class GoviewDataSourceProperties {

    /**
     * 允许连接的网段（CIDR），数据源地址解析出的全部 IP 都须落在列表内
     */
    private List<String> allowedNetworks = new ArrayList<>();
}

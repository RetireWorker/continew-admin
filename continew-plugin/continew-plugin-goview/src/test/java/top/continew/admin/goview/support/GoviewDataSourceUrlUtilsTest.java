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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.exception.GoviewDataSourceConfigException;

import java.util.List;

/**
 * GoView 数据源地址校验测试
 *
 * @author wyf
 * @since 5.0.0
 */
class GoviewDataSourceUrlUtilsTest {

    private static final List<String> ALLOWED = List
        .of("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.1/32", "::1/128");

    @Test
    void shouldAcceptAddressInsideWhitelist() {
        assertThatCode(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://10.1.2.3:3306/sales?useSSL=true", ALLOWED)).doesNotThrowAnyException();
    }

    @Test
    void shouldRejectAddressOutsideWhitelist() {
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://8.8.8.8:3306/sales", ALLOWED))
            .isInstanceOf(GoviewDataSourceConfigException.class)
            .hasMessageContaining("不在允许的网段内");
    }

    @Test
    void shouldRejectWrongUrlPrefix() {
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:postgresql://10.1.2.3:5432/sales", ALLOWED))
            .isInstanceOf(GoviewDataSourceConfigException.class)
            .hasMessageContaining("jdbc:mysql://");
    }

    @Test
    void shouldRejectDangerousParameters() {
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://10.1.2.3:3306/sales?allowLoadLocalInfile=true", ALLOWED))
            .isInstanceOf(GoviewDataSourceConfigException.class)
            .hasMessageContaining("不允许的参数");
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://10.1.2.3:3306/sales?useSSL=false", ALLOWED))
            .isInstanceOf(GoviewDataSourceConfigException.class)
            .hasMessageContaining("不允许关闭 SSL");
    }

    @Test
    void shouldRejectIfAnyMultiHostIsOutsideWhitelist() {
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://10.1.2.3:3306,8.8.8.8:3306/sales", ALLOWED))
            .isInstanceOf(GoviewDataSourceConfigException.class)
            .hasMessageContaining("8.8.8.8");
    }

    @Test
    void shouldParseOracleThinAddress() {
        assertThatCode(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.ORACLE,
            "jdbc:oracle:thin:@10.1.2.3:1521/ORCL", ALLOWED)).doesNotThrowAnyException();
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.ORACLE,
            "jdbc:oracle:thin:@8.8.8.8:1521/ORCL", ALLOWED))
            .isInstanceOf(GoviewDataSourceConfigException.class);
    }

    @Test
    void shouldParseOracleDescriptorAddress() {
        String url = "jdbc:oracle:thin:@(DESCRIPTION=(ADDRESS=(PROTOCOL=TCP)"
            + "(HOST=10.1.2.3)(PORT=1521))(CONNECT_DATA=(SERVICE_NAME=ORCL)))";
        assertThatCode(() -> GoviewDataSourceUrlUtils
            .validate(GoviewDataSourceTypeEnum.ORACLE, url, ALLOWED)).doesNotThrowAnyException();
    }

    @Test
    void shouldParseDmAddress() {
        assertThatCode(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.DM,
            "jdbc:dm://10.1.2.3:5236", ALLOWED)).doesNotThrowAnyException();
    }

    @Test
    void shouldRejectWhenWhitelistIsEmpty() {
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://127.0.0.1:3306/sales", List.of()))
            .isInstanceOf(GoviewDataSourceConfigException.class)
            .hasMessageContaining("未配置允许的数据源网段");
    }

    @Test
    void shouldRejectUnresolvableHost() {
        assertThatThrownBy(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://no-such-host.invalid:3306/sales", ALLOWED))
            .isInstanceOf(GoviewDataSourceConfigException.class)
            .hasMessageContaining("无法解析");
    }

    @Test
    void shouldSplitCommaSeparatedNetworks() {
        assertThatCode(() -> GoviewDataSourceUrlUtils.validate(GoviewDataSourceTypeEnum.MYSQL,
            "jdbc:mysql://127.0.0.1:3306/sales",
            List.of("10.0.0.0/8,127.0.0.1/32"))).doesNotThrowAnyException();
    }

    @Test
    void shouldLoadAllConfiguredDriverClasses() {
        for (GoviewDataSourceTypeEnum type : GoviewDataSourceTypeEnum.values()) {
            assertThatCode(() -> Class.forName(type.getDriverClassName()))
                .as("库型 %s 的驱动应可加载", type.getValue())
                .doesNotThrowAnyException();
        }
    }
}

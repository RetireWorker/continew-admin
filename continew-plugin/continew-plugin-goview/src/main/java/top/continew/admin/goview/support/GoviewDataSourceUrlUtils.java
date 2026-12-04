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

import cn.hutool.core.util.StrUtil;
import top.continew.admin.goview.enums.GoviewDataSourceTypeEnum;
import top.continew.admin.goview.exception.GoviewDataSourceConfigException;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GoView 数据源地址校验
 *
 * <p>
 * 库型决定驱动与 URL 前缀，用户只能填写地址本身；地址还须通过危险参数黑名单与网段白名单。
 * 网段校验会解析域名的全部 A/AAAA 记录，任一地址落在白名单外即拒绝。
 * </p>
 *
 * @author wyf
 * @since 5.0.0
 */
public final class GoviewDataSourceUrlUtils {

    private static final Pattern QUERY_PARAM_PATTERN = Pattern
        .compile("(?i)(?:[?&;])([a-z0-9_.-]+)=([^&;]*)");
    private static final Pattern ORACLE_HOST_PATTERN = Pattern
        .compile("(?i)\\(\\s*HOST\\s*=\\s*([^)\\s]+)\\s*\\)");
    private static final Set<String> FORBIDDEN_PARAM_KEYS = Set
        .of("allowloadlocalinfile", "allowurlinlocalinfile", "autodeserialize",
            "allowloadlocalinfileinpath", "allowmultiqueries", "socketfactory",
            "socketfactoryarg");

    private GoviewDataSourceUrlUtils() {
    }

    /**
     * 校验数据源地址。
     *
     * @param dbType          库型
     * @param jdbcUrl         JDBC 地址
     * @param allowedNetworks 允许的网段（CIDR）
     * @throws GoviewDataSourceConfigException 地址、参数或网段不合法
     */
    public static void validate(GoviewDataSourceTypeEnum dbType, String jdbcUrl,
        List<String> allowedNetworks) {
        if (dbType == null) {
            throw new GoviewDataSourceConfigException("库型不能为空");
        }
        if (StrUtil.isBlank(jdbcUrl)) {
            throw new GoviewDataSourceConfigException("JDBC 地址不能为空");
        }
        String url = jdbcUrl.trim();
        if (!url.startsWith(dbType.getUrlPrefix())) {
            throw new GoviewDataSourceConfigException("JDBC 地址必须以 " + dbType
                .getUrlPrefix() + " 开头");
        }
        checkForbiddenParameters(url);
        List<Cidr> networks = parseNetworks(allowedNetworks);
        List<String> hosts = extractHosts(dbType, url);
        for (String host : hosts) {
            for (InetAddress address : resolve(host)) {
                boolean allowed = networks.stream().anyMatch(network -> network.contains(address));
                if (!allowed) {
                    throw new GoviewDataSourceConfigException("数据库地址 " + host + " 不在允许的网段内");
                }
            }
        }
    }

    private static void checkForbiddenParameters(String url) {
        Matcher matcher = QUERY_PARAM_PATTERN.matcher(url);
        while (matcher.find()) {
            String key = matcher.group(1).toLowerCase(Locale.ROOT);
            String value = matcher.group(2).toLowerCase(Locale.ROOT);
            if (FORBIDDEN_PARAM_KEYS.contains(key)) {
                throw new GoviewDataSourceConfigException("JDBC 地址包含不允许的参数：" + matcher
                    .group(1));
            }
            if ("usessl".equals(key) && "false".equals(value)) {
                throw new GoviewDataSourceConfigException("JDBC 地址不允许关闭 SSL");
            }
            if ("sslmode".equals(key) && ("disable".equals(value) || "disabled".equals(value))) {
                throw new GoviewDataSourceConfigException("JDBC 地址不允许关闭 SSL");
            }
        }
    }

    private static List<String> extractHosts(GoviewDataSourceTypeEnum dbType, String url) {
        String remainder = url.substring(dbType.getUrlPrefix().length());
        if (dbType == GoviewDataSourceTypeEnum.ORACLE) {
            return extractOracleHosts(remainder);
        }
        String authority = cutAt(remainder, "/?;");
        List<String> hosts = new ArrayList<>();
        for (String hostPort : authority.split(",")) {
            String host = extractHost(hostPort);
            if (StrUtil.isBlank(host)) {
                throw new GoviewDataSourceConfigException("无法从 JDBC 地址解析数据库主机");
            }
            hosts.add(host);
        }
        return hosts;
    }

    private static List<String> extractOracleHosts(String remainder) {
        String value = remainder;
        if (value.startsWith("//")) {
            value = value.substring(2);
        }
        if (value.startsWith("(")) {
            List<String> hosts = new ArrayList<>();
            Matcher matcher = ORACLE_HOST_PATTERN.matcher(value);
            while (matcher.find()) {
                hosts.add(matcher.group(1));
            }
            if (hosts.isEmpty()) {
                throw new GoviewDataSourceConfigException("无法从 JDBC 地址解析数据库主机");
            }
            return hosts;
        }
        String host = extractHost(cutAt(value, "/?;"));
        if (StrUtil.isBlank(host)) {
            throw new GoviewDataSourceConfigException("无法从 JDBC 地址解析数据库主机");
        }
        return List.of(host);
    }

    private static String cutAt(String value, String separators) {
        int end = value.length();
        for (int i = 0; i < value.length(); i++) {
            if (separators.indexOf(value.charAt(i)) >= 0) {
                end = i;
                break;
            }
        }
        return value.substring(0, end);
    }

    private static String extractHost(String hostPort) {
        String value = hostPort.trim();
        if (value.startsWith("[")) {
            int end = value.indexOf(']');
            return end > 1 ? value.substring(1, end) : "";
        }
        int lastColon = value.lastIndexOf(':');
        if (lastColon > 0 && value.indexOf(':') == lastColon) {
            return value.substring(0, lastColon);
        }
        return value;
    }

    private static List<InetAddress> resolve(String host) {
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) {
                throw new GoviewDataSourceConfigException("数据库地址无法解析：" + host);
            }
            return List.of(addresses);
        } catch (UnknownHostException e) {
            throw new GoviewDataSourceConfigException("数据库地址无法解析：" + host, e);
        }
    }

    private static List<Cidr> parseNetworks(List<String> allowedNetworks) {
        if (allowedNetworks == null || allowedNetworks.isEmpty()) {
            throw new GoviewDataSourceConfigException("未配置允许的数据源网段，禁止连接外部数据库");
        }
        List<Cidr> networks = new ArrayList<>();
        for (String item : allowedNetworks) {
            if (StrUtil.isBlank(item)) {
                continue;
            }
            for (String segment : item.split(",")) {
                if (StrUtil.isBlank(segment)) {
                    continue;
                }
                String value = segment.trim();
                String[] parts = value.split("/", -1);
                if (parts.length != 2) {
                    throw new GoviewDataSourceConfigException("网段配置不合法：" + value);
                }
                try {
                    InetAddress address = InetAddress.getByName(parts[0]);
                    int prefixLength = Integer.parseInt(parts[1]);
                    if (prefixLength < 0 || prefixLength > address.getAddress().length * 8) {
                        throw new GoviewDataSourceConfigException("网段配置不合法：" + value);
                    }
                    networks.add(new Cidr(address.getAddress(), prefixLength));
                } catch (UnknownHostException | NumberFormatException e) {
                    throw new GoviewDataSourceConfigException("网段配置不合法：" + value, e);
                }
            }
        }
        if (networks.isEmpty()) {
            throw new GoviewDataSourceConfigException("未配置允许的数据源网段，禁止连接外部数据库");
        }
        return networks;
    }

    /**
     * CIDR 网段
     *
     * @param network      网络地址
     * @param prefixLength 前缀长度
     */
    private record Cidr(byte[] network, int prefixLength) {

        /**
         * 判断地址是否属于当前网段。
         *
         * @param address 待判断地址
         * @return 属于时返回 {@code true}
         */
        private boolean contains(InetAddress address) {
            byte[] candidate = address.getAddress();
            if (candidate.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefixLength % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = 0xFF << (8 - remainingBits);
            return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }
}

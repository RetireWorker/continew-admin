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

package top.continew.admin.etl.constant;

/**
 * ETL 常量
 *
 * @author continew
 * @since 2026/7/21
 */
public final class EtlConstants {

    /**
     * 调度任务参数前缀
     */
    public static final String SCHEDULE_ARGS_PREFIX = "etlJobId=";

    /**
     * 引擎回调鉴权请求头
     */
    public static final String CALLBACK_TOKEN_HEADER = "X-ETL-Callback-Token";

    private EtlConstants() {
    }
}

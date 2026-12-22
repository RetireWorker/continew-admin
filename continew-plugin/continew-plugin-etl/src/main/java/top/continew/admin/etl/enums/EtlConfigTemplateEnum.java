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

package top.continew.admin.etl.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * ETL 配置模板枚举
 *
 * <p>
 * 预置常见的 SeaTunnel 配置模板，供前端选择后自动填充任务配置。
 * </p>
 *
 * @author continew
 * @since 2026/7/22
 */
@Getter
@RequiredArgsConstructor
public enum EtlConfigTemplateEnum {

    MYSQL_TO_MYSQL("MySQL 到 MySQL 全量同步", """
        {
          "env": {
            "execution.parallelism": 2,
            "job.mode": "BATCH"
          },
          "source": [
            {
              "plugin_name": "Jdbc",
              "plugin_output": "source_table",
              "url": "jdbc:mysql://${sourceHost}:${sourcePort}/${sourceDatabase}",
              "driver": "${sourceDriver}",
              "username": "${sourceUsername}",
              "password": "${sourcePassword}",
              "query": "SELECT * FROM ${sourceTable}"
            }
          ],
          "sink": [
            {
              "plugin_name": "Jdbc",
              "plugin_input": "source_table",
              "url": "jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}",
              "driver": "${sinkDriver}",
              "username": "${sinkUsername}",
              "password": "${sinkPassword}",
              "database": "${sinkDatabase}",
              "table": "${sinkTable}",
              "schema": "${sinkSchema}",
              "generate_sink_sql": true
            }
          ]
        }"""),
    MYSQL_TO_KAFKA("MySQL 到 Kafka", """
        {
          "env": {
            "execution.parallelism": 2,
            "job.mode": "STREAMING"
          },
          "source": [
            {
              "plugin_name": "MySQL-CDC",
              "plugin_output": "cdc_table",
              "hostname": "${sourceHost}",
              "port": ${sourcePort},
              "username": "${sourceUsername}",
              "password": "${sourcePassword}",
              "database-names": ["${sourceDatabase}"],
              "table-names": ["${sourceDatabase}.${sourceTable}"]
            }
          ],
          "sink": [
            {
              "plugin_name": "Kafka",
              "plugin_input": "cdc_table",
              "topic": "${kafkaTopic}",
              "bootstrap.servers": "${kafkaBrokers}",
              "format": "json"
            }
          ]
        }"""),
    KAFKA_TO_MYSQL("Kafka 到 MySQL", """
        {
          "env": {
            "execution.parallelism": 2,
            "job.mode": "STREAMING"
          },
          "source": [
            {
              "plugin_name": "Kafka",
              "plugin_output": "kafka_topic",
              "topic": "${kafkaTopic}",
              "bootstrap.servers": "${kafkaBrokers}",
              "consumer.group": "${consumerGroup}",
              "format": "json"
            }
          ],
          "sink": [
            {
              "plugin_name": "Jdbc",
              "plugin_input": "kafka_topic",
              "url": "jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}",
              "driver": "${sinkDriver}",
              "username": "${sinkUsername}",
              "password": "${sinkPassword}",
              "database": "${sinkDatabase}",
              "table": "${sinkTable}",
              "schema": "${sinkSchema}",
              "generate_sink_sql": true
            }
          ]
        }"""),

    // ==================== CDC 模板 ====================

    MYSQL_CDC_TO_KAFKA("MySQL CDC 到 Kafka", """
        {
          "env": {
            "execution.parallelism": 2,
            "job.mode": "STREAMING"
          },
          "source": [
            {
              "plugin_name": "MySQL-CDC",
              "plugin_output": "cdc_table",
              "hostname": "${sourceHost}",
              "port": ${sourcePort},
              "username": "${sourceUsername}",
              "password": "${sourcePassword}",
              "database-names": ["${sourceDatabase}"],
              "table-names": ["${sourceDatabase}.${sourceTable}"]
            }
          ],
          "sink": [
            {
              "plugin_name": "Kafka",
              "plugin_input": "cdc_table",
              "topic": "${kafkaTopic}",
              "bootstrap.servers": "${kafkaBrokers}",
              "format": "json"
            }
          ]
        }"""),
    MYSQL_CDC_TO_JDBC("MySQL CDC 到 JDBC", """
        {
          "env": {
            "execution.parallelism": 2,
            "job.mode": "STREAMING"
          },
          "source": [
            {
              "plugin_name": "MySQL-CDC",
              "plugin_output": "cdc_table",
              "hostname": "${sourceHost}",
              "port": ${sourcePort},
              "username": "${sourceUsername}",
              "password": "${sourcePassword}",
              "database-names": ["${sourceDatabase}"],
              "table-names": ["${sourceDatabase}.${sourceTable}"]
            }
          ],
          "sink": [
            {
              "plugin_name": "Jdbc",
              "plugin_input": "cdc_table",
              "url": "jdbc:mysql://${sinkHost}:${sinkPort}/${sinkDatabase}",
              "driver": "${sinkDriver}",
              "username": "${sinkUsername}",
              "password": "${sinkPassword}",
              "table": "${sinkTable}",
              "schema": "${sinkSchema}",
              "generate_sink_sql": true
            }
          ]
        }"""),
    ORACLE_CDC_TO_KAFKA("Oracle CDC 到 Kafka", """
        {
          "env": {
            "execution.parallelism": 2,
            "job.mode": "STREAMING"
          },
          "source": [
            {
              "plugin_name": "Oracle-CDC",
              "plugin_output": "cdc_table",
              "hostname": "${sourceHost}",
              "port": ${sourcePort},
              "username": "${sourceUsername}",
              "password": "${sourcePassword}",
              "database-names": ["${sourceDatabase}"],
              "table-names": ["${sourceDatabase}.${sourceTable}"]
            }
          ],
          "sink": [
            {
              "plugin_name": "Kafka",
              "plugin_input": "cdc_table",
              "topic": "${kafkaTopic}",
              "bootstrap.servers": "${kafkaBrokers}",
              "format": "json"
            }
          ]
        }"""),
    POSTGRES_CDC_TO_KAFKA("PostgreSQL CDC 到 Kafka", """
        {
          "env": {
            "execution.parallelism": 2,
            "job.mode": "STREAMING"
          },
          "source": [
            {
              "plugin_name": "Postgres-CDC",
              "plugin_output": "cdc_table",
              "hostname": "${sourceHost}",
              "port": ${sourcePort},
              "username": "${sourceUsername}",
              "password": "${sourcePassword}",
              "database-names": ["${sourceDatabase}"],
              "table-names": ["${sourceDatabase}.${sourceTable}"]
            }
          ],
          "sink": [
            {
              "plugin_name": "Kafka",
              "plugin_input": "cdc_table",
              "topic": "${kafkaTopic}",
              "bootstrap.servers": "${kafkaBrokers}",
              "format": "json"
            }
          ]
        }""");

    /**
     * 模板名称
     */
    private final String name;

    /**
     * 模板配置 JSON
     */
    private final String configJson;
}

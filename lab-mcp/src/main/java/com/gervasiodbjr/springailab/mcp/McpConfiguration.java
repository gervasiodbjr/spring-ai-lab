package com.gervasiodbjr.springailab.mcp;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LabMcpProperties.class)
class McpConfiguration {
}

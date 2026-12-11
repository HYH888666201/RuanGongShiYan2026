package edu.studytime.cloud;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** D 模块云端配置：注册 RestClient 与配置属性。 */
@Configuration
@EnableConfigurationProperties(CloudProperties.class)
public class CloudConfig {

    @Bean
    public RestClient cloudRestClient(CloudProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeoutMs());
        factory.setReadTimeout(properties.getRequestTimeoutMs());
        return RestClient.builder().requestFactory(factory).build();
    }
}

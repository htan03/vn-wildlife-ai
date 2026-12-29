package org.vnwildlife.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.ResourceUrlEncodingFilter;
import org.springframework.web.servlet.resource.VersionResourceResolver;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class AdminStaticResourceConfig implements WebMvcConfigurer {
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        addVersionedResources(registry, "css");
        addVersionedResources(registry, "js");
    }

    private void addVersionedResources(ResourceHandlerRegistry registry, String directory) {
        // URL Thymeleaf đổi theo nội dung file; URL cũ không phiên bản vẫn được phục vụ.
        registry.addResourceHandler("/" + directory + "/**")
                .addResourceLocations("classpath:/static/" + directory + "/")
                .setCacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .resourceChain(true)
                .addResolver(new VersionResourceResolver().addContentVersionStrategy("/**"));
    }

    @Bean
    ResourceUrlEncodingFilter resourceUrlEncodingFilter() {
        return new ResourceUrlEncodingFilter();
    }
}

package com.serv.configuration;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Spring MVC wiring: the current-user argument resolver, and the interceptors run after an advertiser's own
 * changes (live refresh of their profile, city alerts when they become public in a new zone).
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final CurrentUserArgumentResolver userArgumentResolver;
    private final WorkerChangeNotifier workerChangeNotifier;
    private final CityArrivalInterceptor cityArrivalInterceptor;

    @Override
    public void addInterceptors(org.springframework.web.servlet.config.annotation.InterceptorRegistry registry) {
        registry.addInterceptor(workerChangeNotifier).addPathPatterns("/account/worker/**");
        registry.addInterceptor(cityArrivalInterceptor).addPathPatterns("/account/worker/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(userArgumentResolver);
    }
}
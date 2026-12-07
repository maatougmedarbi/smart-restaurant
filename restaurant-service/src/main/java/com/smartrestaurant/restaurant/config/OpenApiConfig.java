package com.smartrestaurant.restaurant.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Metadata of the generated OpenAPI document.
 * Swagger UI: /swagger-ui.html - OpenAPI: /v3/api-docs (JSON) and /v3/api-docs.yaml
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI restaurantServiceOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Smart Restaurant - Restaurant Service API")
                .version("v1")
                .description("REST API to manage restaurants, menus and dishes. All prices are in TND."));
    }
}

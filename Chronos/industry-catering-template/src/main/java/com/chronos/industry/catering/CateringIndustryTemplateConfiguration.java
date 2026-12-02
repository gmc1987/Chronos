package com.chronos.industry.catering;

import com.chronos.industry.api.*;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CateringIndustryTemplateConfiguration {
    @Bean
    IndustryTemplateProvider cateringIndustryTemplate() {
        return () -> new IndustryMetadata("CATERING", "餐饮供应链", "1.0.0",
                new IndustryBranding("Chronos 餐饮供应链", "Chronos 餐饮", "餐饮供应链工作台",
                        "餐饮供应链工作台", "使用平台账号登录后选择集团", "经营组织", "部门", "员工"),
                List.of(new OrganizationTypeDefinition("CATERING_GROUP", "餐饮集团", 10),
                        new OrganizationTypeDefinition("STORE", "门店", 20),
                        new OrganizationTypeDefinition("WAREHOUSE", "仓库", 30),
                        new OrganizationTypeDefinition("CENTRAL_KITCHEN", "中央厨房", 40)),
                List.of(new DirectoryOptionDefinition("ADMINISTRATIVE", "管理部门", 10),
                        new DirectoryOptionDefinition("OPERATIONS", "运营部门", 20)),
                List.of(new DirectoryOptionDefinition("PROCUREMENT", "采购", 10),
                        new DirectoryOptionDefinition("WAREHOUSE", "仓储", 20),
                        new DirectoryOptionDefinition("STORE_OPERATIONS", "门店运营", 30)),
                List.of(new IndustryFeatureDefinition("catering-tenancy", "餐饮集团管理", true)),
                List.of());
    }
}

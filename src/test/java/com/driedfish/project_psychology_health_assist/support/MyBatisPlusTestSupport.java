package com.driedfish.project_psychology_health_assist.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

// 单元测试里没有 Spring，MyBatis-Plus 的 lambda 条件拿不到实体元数据，
// 必须先手动初始化，否则 LambdaQueryWrapper 抛 "can not find lambda cache"
public final class MyBatisPlusTestSupport {

    private MyBatisPlusTestSupport() {
    }

    public static void initEntity(Class<?>... entities) {
        MybatisConfiguration configuration = new MybatisConfiguration();
        for (Class<?> entity : entities) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), entity);
        }
    }
}

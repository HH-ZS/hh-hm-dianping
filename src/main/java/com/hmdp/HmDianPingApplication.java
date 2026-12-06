package com.hmdp;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * 黑马点评启动类。
 * <p>
 * 说明：
 * 1. Spring Boot 会自动配置事务管理器，并自动开启 @Transactional 的代理支持
 * （相当于内置了 @EnableTransactionManagement），所以这里不需要手写事务相关的注解；
 * 2. 这里加了 @EnableAspectJAutoProxy(exposeProxy = true)，是为了能用
 * AopContext.currentProxy() 拿到代理对象（课程里的做法）。
 * 本项目的 VoucherOrderServiceImpl 目前用的是"注入自身"拿代理，两种方式效果一样，留哪个都行。
 */
@MapperScan("com.hmdp.mapper")
// @MapperScan：扫描 MyBatis 的 Mapper 接口所在包，把每个接口注册成 Bean。
// 所以 ShopMapper、VoucherOrderMapper 这些接口不用加 @Mapper 注解也能被注入。
@EnableAspectJAutoProxy(exposeProxy = true)
// @EnableAspectJAutoProxy(exposeProxy = true)：
// 把当前线程正在执行的代理对象暴露到 AopContext 里，
// 这样就可以用 AopContext.currentProxy() 拿到代理，解决"自调用导致 @Transactional 失效"。
// 本项目的 VoucherOrderServiceImpl 是"注入自身"拿代理的，两种方式任选其一，都留着不冲突。
@SpringBootApplication
// @SpringBootApplication 是三个注解的组合：
//   @SpringBootConfiguration —— 标记这是配置类
//   @EnableAutoConfiguration —— 开启自动配置（根据依赖自动装配 Redis、DataSource、MVC 等）
//   @ComponentScan          —— 扫描当前包及子包下的 @Component/@Service/@RestController 等
public class HmDianPingApplication {

    public static void main(String[] args) {
        // 启动内嵌 Tomcat，端口取自 application.yaml 的 server.port（当前是 8081）
        SpringApplication.run(HmDianPingApplication.class, args);
    }

}

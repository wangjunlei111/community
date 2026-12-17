package com._596.community.interceptor;

import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.*;
import org.springframework.stereotype.Component;
import java.sql.Connection;

@Component
@Slf4j
@Intercepts(@Signature(type=StatementHandler.class, method="prepare", args={Connection.class,Integer.class}))
public class SqlTemplateLogger implements Interceptor {
    @Override
    public Object intercept(Invocation call) throws Throwable {
        if (!log.isDebugEnabled()) return call.proceed();
        StatementHandler handler = (StatementHandler) call.getTarget();
        // 仅输出预编译模板，不输出用户传入的绑定参数。
        log.debug("SQL {}", handler.getBoundSql().getSql().replaceAll("\\s+", " ").strip());
        return call.proceed();
    }
}

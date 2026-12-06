package com.hmdp.utils;

import io.lettuce.core.ScanCursor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

@Component
//全局id生成器
public class RedisWorker {
    private static final long BEGIN_TIMESTAMP=1788652800L;
    private static final int COUNT_BITS=32;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    public long nextId(String prefix){
        //计算时间戳
        LocalDateTime now = LocalDateTime.now();
        long epochSecond = now.toEpochSecond(ZoneOffset.UTC);
        long timestamp=epochSecond-BEGIN_TIMESTAMP;
    //计数器
        //利用日期来设置key
        String date = now.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        Long count = stringRedisTemplate.opsForValue().increment("icr" + prefix + ":"+date);
    //将俩者进行拼接
        return timestamp<<COUNT_BITS|count;
    }


}

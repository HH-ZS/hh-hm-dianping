package com.hmdp.utils;


import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSON;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.entity.Shop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static com.hmdp.utils.RedisConstants.CACHE_NULL_TTL;
import static com.hmdp.utils.RedisConstants.CACHE_SHOP_KEY;

@Slf4j
@Component
public class CacheClient {
@Resource
    private StringRedisTemplate stringRedisTemplate;
//设置TTL
    public void set(String key, Object value, Long time, TimeUnit unit){
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value),time,unit);
    }
//设置逻辑过期
    public void setWithLogicalExpire(String key,Object value,Long time,TimeUnit unit){
        RedisData redisData=new RedisData();
        RedisData.builder().data(value).expireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time))).build();

    }
    //解决缓存穿透
    public <R,ID>R queryWithPassThrough(String Prefix , ID id, Class<R> type, Function<ID,R>dpFallBack,Long time,TimeUnit unit){
        //根据id到redis中查询数据
        String key=Prefix+id;
            String json = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isNotBlank(json)){
            //命中，将json反转为对象
            return JSONUtil.toBean(json,type);
        }
       if(json!=null){
           return null;
       }
//未命中到数据库查询
        R r = dpFallBack.apply(id);
    if(r==null){
        stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
        return null;
    }
    this.set(key,r,time,unit);
    return r;
    }



}

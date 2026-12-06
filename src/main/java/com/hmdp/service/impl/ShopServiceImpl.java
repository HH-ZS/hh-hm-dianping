package com.hmdp.service.impl;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.conditions.query.QueryChainWrapper;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.RedisData;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {
   @Resource
     private  StringRedisTemplate stringRedisTemplate;

    public  Result queryById(Long id) {
        Shop shop = queryWithMutex(id);
        if(shop==null){
            return Result.fail("未查到该商铺");
        }
        return Result.ok(shop);
       }
       //根据id来更新商店数据
    //通过互斥锁来解决缓存击穿和缓存穿透
    public Shop queryWithMutex(Long id){
        //根据id到redis中查询数据
        String key=CACHE_SHOP_KEY  + id;
        String JsonShop = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isNotBlank(JsonShop)){
            //直接返回数据
            Shop shop = JSONUtil.toBean(JsonShop, Shop.class);
            return shop;
        }
        if(JsonShop!=null){
            return null;
        }
        //获取互斥锁
        String LockKey="local:shop:"+id;
        boolean isLock=tryLock(LockKey);
        //如果该线程未获取到锁，则休眠后递归
       if(isLock==false){
           try {
               Thread.sleep(30);
           } catch (InterruptedException e) {
               throw new RuntimeException(e);
           }
           return queryWithMutex(id);
       }
        try {
            String JsonShop2 = stringRedisTemplate.opsForValue().get(key);
            if (StrUtil.isNotBlank(JsonShop2)) {
                return JSONUtil.toBean(JsonShop2, Shop.class);
            }
            Shop shop = getById(id);
            if(shop==null){
                stringRedisTemplate.opsForValue().set(key,"", CACHE_NULL_TTL,TimeUnit.MINUTES);
                return null;
            }
            stringRedisTemplate.opsForValue().set(
                    key, JSONUtil.toJsonStr(shop), CACHE_SHOP_TTL, TimeUnit.MINUTES);
                return shop;
        }
        finally {unlock(LockKey);}


    }
    //通过逻辑过期来解决缓存击穿
    //创建线程池来是实现独立线程
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    public Shop queryWithLogicalExpire(Long id){
        //根据id到redis中查询数据
        String key=CACHE_SHOP_KEY  + id;
        String JsonShop = stringRedisTemplate.opsForValue().get(key);
       if(StrUtil.isBlank(JsonShop)){
           return null;
       }
      //命中，将json反转为对象
        RedisData redisData = JSONUtil.toBean(JsonShop, RedisData.class);
        JSONObject data =(JSONObject) redisData.getData();
        Shop shop = JSONUtil.toBean(data, Shop.class);
        //判断该数据是否过期
        LocalDateTime expireTime = redisData.getExpireTime();
        if(expireTime.isAfter(LocalDateTime.now())){
            return shop;
        }
 //若过期，则进行缓存重建
        String LockKey=LOCK_SHOP_KEY+id;
        boolean Lock = tryLock(LockKey);
        //判断是否获取到锁
        if(Lock){
            //抢到锁，提交任务给线程池，由独立线程去重建缓存
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    this.saveShop2Redis(id, 30L);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    //重建完成后才释放锁，无论查到数据还是抛异常都释放
                    unlock(LockKey);
                }
            });
        }
        //没抢到锁的线程不重建，直接返回旧数据
       return shop;
    }

    @Override
    @Transactional
    public Result update(Shop shop) {
        //更新数据库
        if(shop.getId()==null){
            return Result.fail("未查询到该商铺");
        }
        updateById(shop);
      //删除redis中的数据
        Long id = shop.getId();
        stringRedisTemplate.delete(CACHE_SHOP_KEY+id);
        return Result.ok();
    }
    //互斥锁
    public boolean tryLock(String key){
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 2L, TimeUnit.MINUTES);
        return BooleanUtil.isTrue(flag);
    }
    //销毁锁
    public void unlock(String key) {
        stringRedisTemplate.delete(key);
    }
    //往redis中放置热点数据(逻辑过期)
    public void saveShop2Redis(Long id,Long expireSeconds){
        //1.查询店铺数据
        Shop shop = getById(id);
        //2.封装逻辑过期时间
        RedisData redisData=RedisData.builder()
                        .data(shop)
                .expireTime(LocalDateTime.now().plusSeconds(expireSeconds)).build();
        //3.写入redis，注意这里不设置TTL，靠expireTime控制逻辑过期
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, JSONUtil.toJsonStr(redisData));
    }


}



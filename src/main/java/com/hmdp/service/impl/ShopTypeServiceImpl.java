package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    private static final String CACHE_SHOP_TYPE_LIST_KEY = "cache:shop-type:list";

    @Override
    public Result queryList() {
       //从redis中查缓存
        String key=CACHE_SHOP_TYPE_LIST_KEY;
        String JsonType=stringRedisTemplate.opsForValue().get(key);
    if(StrUtil.isNotBlank(JsonType)){
        List<ShopType>TypeList=JSONUtil.toList(JsonType,ShopType.class);
        return Result.ok(TypeList);
    }
  //若redis未命中，去数据库中查询
        List<ShopType> TypeList = query().orderByAsc("sort").list();
       //写入redis
        stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(TypeList),
                30,
                TimeUnit.MINUTES);

        return Result.ok(TypeList);
    }
}

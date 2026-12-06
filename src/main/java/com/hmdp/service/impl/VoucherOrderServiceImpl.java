package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.Result;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.utils.RedisWorker;
import com.hmdp.utils.SimpleRedisLock;
import com.hmdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.Executor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.awt.event.WindowFocusListener;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * <p>
 * 秒杀券下单实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
@Slf4j
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    @Resource
    private SeckillVoucherServiceImpl seckillVoucherService;
    @Resource
    private RedissonClient redissonClient;
private IVoucherOrderService proxy;

    @Resource
    private RedisWorker redisWorker;
@Resource
private StringRedisTemplate stringRedisTemplate;

private static final DefaultRedisScript<Long>SECKILL_SCRIPT;
    /**
     * 秒杀券下单入口。
     * 只做"廉价、无副作用"的校验，然后把真正的写操作交给 createVoucherOrder。
     */
    static{
        SECKILL_SCRIPT=new DefaultRedisScript<>();
        SECKILL_SCRIPT.setResultType(Long.class);
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));


    }
    //创建阻塞队列
    private BlockingQueue<VoucherOrder> orderTask=new ArrayBlockingQueue<>(1024*1024);
    //创建线程池
    private static final ExecutorService SECKILL_ORDER_EXECUTOR= Executors.newSingleThreadExecutor();
    String queueName="stream.orders";
    @PostConstruct
    private void init(){
        // 组已存在会报 BUSYGROUP，必须捕获，否则容器启动失败
        try {
            stringRedisTemplate.opsForStream().createGroup(queueName, "g1");
        } catch (Exception e) {
            log.info("消费者组已存在，无需重复创建");
        }
        SECKILL_ORDER_EXECUTOR.submit(new VoucherOrderHandler());
    }
    //创建线程任务
    private class VoucherOrderHandler implements Runnable{


        @Override
        public void run() {
        while(true){
            try{
                //从消息队列中获取消息
                List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(Consumer.from("g1", "c1"),
                        StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                        StreamOffset.create(queueName, ReadOffset.lastConsumed()));
                //判断消息是否获取成功
                if(list==null||list.isEmpty()){
                continue;
            }
      //解析数据
                MapRecord<String, Object, Object> record= list.get(0);
                Map<Object, Object> values = record.getValue();
                VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(values, new VoucherOrder(), true);
                handlerVoucherOrder(voucherOrder);
                //通过ack来确定消息完成
                stringRedisTemplate.opsForStream().acknowledge(queueName,"g1",record.getId());

            }catch (Exception e) {
                log.error("处理订单异常", e);
                // 若出现异常，则从 pending-list 中取消息重新处理
                handlePendinglist();
            }

        }
//             while(true){
//                 try {
//                     VoucherOrder voucherOrder = orderTask.take();
//                     handlerVoucherOrder(voucherOrder);
//                 } catch (InterruptedException e) {
//                       log.info("订单信息异常，"+e);
//
//                 }
//
//
//             }
//        }
    }

        private void handlePendinglist() {
            while(true){
                try{
                    //从pending-list队列中获取消息
                    List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(Consumer.from("g1", "c1"),
                            StreamReadOptions.empty().count(1),
                            StreamOffset.create(queueName, ReadOffset.from("0")));
                    //判断消息是否获取成功
                    if(list==null||list.isEmpty()){
                       break;
                    }
                    //解析数据
                    MapRecord<String, Object, Object> record= list.get(0);
                    Map<Object, Object> values = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(values, new VoucherOrder(), true);
                    handlerVoucherOrder(voucherOrder);
                    //通过ack来确定消息完成
                    stringRedisTemplate.opsForStream().acknowledge(queueName,"g1",record.getId());

                }catch (Exception e) {
                    log.error("处理pending-list订单异常", e);
                    // 失败后必须歇一下再重试，否则 while(true) 空转疯狂刷日志
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException interruptedException) {
                        interruptedException.printStackTrace();
                    }
                }

            }


        }
        }

        private void handlerVoucherOrder(VoucherOrder voucherOrder) {
        // 创建锁对象
        Long orderId = voucherOrder.getId();
        Long userId=voucherOrder.getUserId();
        Long voucherId=voucherOrder.getVoucherId();
        RLock lock = redissonClient.getLock("lock:order"+userId);
       boolean isLock = lock.tryLock();
        if (!isLock) {
            log.info("未获取到锁");
            return ;
        }
        try {
            // 通过代理调用，@Transactional 才生效；锁包住事务，提交发生在解锁之前
            proxy.createVoucherOrder(voucherOrder);
        } finally {
            // 必须放在 finally，否则抛异常时锁会一直留到 TTL 到期


         lock.unlock();

    }}

    @Override
    public Result seckillVoucher(Long voucherId) {
//        // 1. 查券：只读操作，放在锁外，允许所有线程并发执行
//        SeckillVoucher voucher = seckillVoucherService.getById(voucherId);
//        if (voucher == null) {
//            return Result.fail("优惠券不存在");
//        }
//        // 2. 校验活动是否开始
//        if (voucher.getBeginTime().isAfter(LocalDateTime.now())) {
//            return Result.fail("该优惠券活动尚未开始");
//        }
//        // 3. 校验活动是否结束
//        if (voucher.getEndTime().isBefore(LocalDateTime.now())) {
//            return Result.fail("该优惠券活动已结束");
//        }
//        // 4.
//        if (voucher.getStock() < 1) {
//            return Result.fail("该优惠券已售完");
//        }

        // 5. 按用户加锁：key 相同才互斥，不同用户各有一把锁，互不阻塞//获取订单id
                long orderId=redisWorker.nextId("order");
        Long userId = UserHolder.getUser().getId();
//        // 创建锁对象
//        RLock lock = redissonClient.getLock("lock:order"+userId);
//        boolean isLock = lock.tryLock();
//        if (!isLock) {
//            return Result.fail("不允许重复下单");
//        }
//        try {
//            // 通过代理调用，@Transactional 才生效；锁包住事务，提交发生在解锁之前
//            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
//            return proxy.createVoucherOrder(voucherId);
//        } finally {
//            // 必须放在 finally，否则抛异常时锁会一直留到 TTL 到期
//
//
//         lock.unlock();

        Long result = stringRedisTemplate.execute(
                SECKILL_SCRIPT, Collections.emptyList(),voucherId.toString(),userId.toString(),String.valueOf(orderId)
        );
int r=result.intValue();
if(r!=0){
    return Result.fail(r==1?"库存不足":"不能重复下单");
}
//将消息从消息队列中取出


//将订单信息放入消息队列当中
//        VoucherOrder voucherOrder = new VoucherOrder();
//        voucherOrder.setVoucherId(voucherId);
//        voucherOrder.setUserId(userId);
//        voucherOrder.setId(orderId);
//        orderTask.add(voucherOrder);
     // 给成员变量赋值，消费者线程调用 handlerVoucherOrder 时才能拿到代理对象
     proxy = (IVoucherOrderService) AopContext.currentProxy();
//
       return  Result.ok(orderId);
    }


    /**
     * 真正下单：一人一单校验 + 扣库存 + 落订单。
     * 这三步必须在同一个事务、同一把锁里完成。
     */
    @Override
    @Transactional
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        // 1. 一人一单校验：count 和后面的 insert 必须在同一个临界区，
        //    否则 100 个线程会同时读到 count = 0，全部通过校验
        // 消费者线程没有登录态 ThreadLocal，userId 必须从消息里的订单对象取
        Long userId = voucherOrder.getUserId();
        int count = query()
                .eq("user_id", userId)      // 注意：这里写数据库列名 user_id，不是实体属性名 userId
                .eq("voucher_id", voucherOrder.getVoucherId())
                .count();
        if (count > 0) {
           // return Result.fail("用户已经购买过一次！");
            log.info("用户已经购买过一次");
        }

        // 2. 扣库存：把 stock > 0 写进 WHERE 条件，靠数据库行锁保证不会超卖，
        //    库存为 0 时这条 UPDATE 影响 0 行，update() 返回 false
        boolean success = seckillVoucherService.update()
                .setSql("stock = stock - 1")
                .eq("voucher_id", voucherOrder.getVoucherId())
                .gt("stock", 0)
                .update();
        if (!success) {
          //  return Result.fail("库存不足，下单失败");
            log.info("库存不足，下单失败");
        }

        // 3. 创建订单：字段都来自消息里的 voucherOrder（Lua 已经扣过库存、生成过 orderId）
        save(voucherOrder);
    }
}



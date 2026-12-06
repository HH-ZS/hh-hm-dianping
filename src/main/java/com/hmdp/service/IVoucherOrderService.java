package com.hmdp.service;

import com.hmdp.dto.Result;
import com.hmdp.entity.VoucherOrder;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IVoucherOrderService extends IService<VoucherOrder> {

    /**
     * 秒杀券下单入口：校验活动时间、库存，然后按用户加锁
     */
    Result seckillVoucher(Long voucherId);

    /**
     * 实现一人一单：真正扣库存并创建订单。
     * 单独声明在接口里，是为了让 seckillVoucher 能用"注入的代理对象"调用它，
     * 从而让 @Transactional 生效（this 自调用不会走 AOP）。
     */
    void createVoucherOrder(VoucherOrder voucherOrder);
}

package com.hmdp.utils;

public interface Lock {
    //获取锁
    boolean tryLock(Long timeoutSec);
    //释放锁
    void unlock();
}

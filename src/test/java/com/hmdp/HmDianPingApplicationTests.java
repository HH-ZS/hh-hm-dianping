package com.hmdp;

import com.hmdp.service.impl.ShopServiceImpl;
import jdk.jfr.Enabled;
import org.junit.Test;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;

@SpringBootTest
class HmDianPingApplicationTests {
    @Resource
    public ShopServiceImpl shopService;
    @Test
    void testSaveShop(){
        shopService.saveShop2Redis(1L,10L);

    }


}

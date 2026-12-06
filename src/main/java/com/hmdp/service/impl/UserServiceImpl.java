package com.hmdp.service.impl;

import ch.qos.logback.core.util.TimeUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RegexUtils;
import com.hmdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.BitFieldSubCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import javax.servlet.http.HttpSession;

import java.nio.file.CopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;
import static com.hmdp.utils.SystemConstants.USER_NICK_NAME_PREFIX;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
@Slf4j
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {
@Resource
private StringRedisTemplate stringRedisTemplate;
//发送验证码
    public Result sendCode(String phone, HttpSession session) {
        //检验手机号
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("手机号格式不正确!");
        }
      //检验正确，生成验证码
        String code = RandomUtil.randomNumbers(6);
      //保存验证码到redis中
      stringRedisTemplate.opsForValue().set(LOGIN_CODE_KEY+phone,code,LOGIN_CODE_TTL, TimeUnit.MINUTES);

      //发送验证码
        log.debug("发送验证码成功，验证码为："+code);

        return Result.ok();
    }

    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        //检验手机号
        String phone=loginForm.getPhone();
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("手机号格式不正确!");
        }
        //检验验证码,从redis中获取验证码
        String cachCode=stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY+phone);
        String code=loginForm.getCode();
      if(cachCode==null||!cachCode.equals(code)){
          return Result.fail("登录失败！");
      }
        //若验证码正确,查验是否为新用户
        User user = query().eq("phone", phone).one();
      if(user==null){
          //该用户为新用户
          user=creatUserWithPhone(phone);
      }
     //将用户保存到session当中
       String token= UUID.randomUUID().toString(true);
       UserDTO userDTO=BeanUtil.copyProperties(user,UserDTO.class);
      //将对象转换为HashMap进行redis存储(此处有一个注意点，userDTO中的id为long类型，而map的value的类型为string)
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO,new HashMap<>(), CopyOptions.create().
                setIgnoreNullValue(true).setFieldValueEditor((fieldName,fieldValue)->fieldValue.toString()
                ));
        String TokenKey=LOGIN_USER_KEY+token;
        stringRedisTemplate.opsForHash().putAll(TokenKey,userMap);
       //要先存储到redis中，才可以设置有效期
        stringRedisTemplate.expire(TokenKey,LOGIN_USER_TTL,TimeUnit.MINUTES);
        //返回token到前端
        return Result.ok(token);
    }

    @Override
    public Result sign() {
        UserDTO user = UserHolder.getUser();
        Long userId = user.getId();
        LocalDateTime now = LocalDateTime.now();
        //将时间格式化
        String format = now.format(DateTimeFormatter.ofPattern("yyyyMM"));
        String key="sign:"+userId+format;
        //判断是哪一天
        int dayOfMonth = now.getDayOfMonth();
        stringRedisTemplate.opsForValue().setBit(key,dayOfMonth-1,true);
        return Result.ok();
    }

    @Override
    public Result signCount() {
        UserDTO user = UserHolder.getUser();
        Long userId = user.getId();
        LocalDateTime now = LocalDateTime.now();
        //将时间格式化
        String format = now.format(DateTimeFormatter.ofPattern("yyyyMM"));
        String key="sign:"+userId+format;
        //判断是哪一天
        int dayOfMonth = now.getDayOfMonth();
        List<Long> longs = stringRedisTemplate.opsForValue().
                bitField(key, BitFieldSubCommands.create().
                        get(BitFieldSubCommands.BitFieldType.unsigned(dayOfMonth)).valueAt(0));
        if(longs==null||longs.isEmpty()){
            return Result.ok("0");
        }
        Long num = longs.get(0);
        int count=0;
        if(num==null||num==0){
            return Result.ok("0");
        }
       while(true){
           if((num&1)==0){
               break;
           }else{
               count++;
           }
         num>>>=1;
       }
       return Result.ok(count);
    }

    private User creatUserWithPhone(String phone){
        User user=new User();
        user.setPhone(phone);
        user.setNickName(USER_NICK_NAME_PREFIX +RandomUtil.randomString(10));
        save(user);
  return user;
  }



}

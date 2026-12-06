package com.hmdp.service;

import com.hmdp.dto.Result;
import com.hmdp.entity.Blog;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IBlogService extends IService<Blog> {
//查看点评
    Result queryById(Long id);

    Result queryHotBlog(Integer current);
    //点赞功能
    Result LikeBlog(Long id);
//查询点赞排名
    Result queryBlogLikes(Long id);

    Result saveblog(Blog blog);
//分页查询
    Result queryBlogOfFollow(Long max, Integer offest);
}

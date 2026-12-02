package com.driedfish.project_psychology_health_assist.service;

import com.driedfish.project_psychology_health_assist.common.DTO.command.UserUpdateCommandDTO;
import com.driedfish.project_psychology_health_assist.common.entity.User;
import com.driedfish.project_psychology_health_assist.mapper.UserMapper;
import com.driedfish.project_psychology_health_assist.util.JwtTokenUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 头像来源白名单：只接受本站 /uploads/ 路径，防止把 <img src> 指向外部追踪地址
class UserServiceAvatarTest {

    private UserMapper userMapper;
    private UserService userService;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        userService = new UserService(mock(JwtTokenUtil.class), userMapper);
        when(userMapper.selectById(any())).thenReturn(User.builder().id(1L).username("u").build());
    }

    @Test
    @DisplayName("外部 URL 被丢弃（存 null，不改原头像）")
    void 外部地址不落库() {
        userService.updateUser(1L, dto("https://tracker.example.com/pixel.png"));

        assertEquals(null, capturedAvatar());
    }

    @Test
    @DisplayName("本站上传路径保留")
    void 本地上传路径保留() {
        userService.updateUser(1L, dto("/uploads/avatars/a.png"));

        assertEquals("/uploads/avatars/a.png", capturedAvatar());
    }

    @Test
    @DisplayName("空字符串视为不修改")
    void 空值不落库() {
        userService.updateUser(1L, dto(""));

        assertNull(capturedAvatar());
    }

    private UserUpdateCommandDTO dto(String avatar) {
        UserUpdateCommandDTO dto = new UserUpdateCommandDTO();
        dto.setAvatar(avatar);
        return dto;
    }

    private String capturedAvatar() {
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateById(captor.capture());
        return captor.getValue().getAvatar();
    }
}

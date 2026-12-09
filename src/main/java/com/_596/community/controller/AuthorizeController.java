package com._596.community.controller;

import com._596.community.dto.AccessTokenDTO;
import com._596.community.dto.GithubUser;
import com._596.community.mapper.UserMapper;
import com._596.community.model.User;
import com._596.community.provider.GithubProvider;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.serializer.SerializerFeature;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.util.UUID;

@Controller
public class AuthorizeController {
    private static final Logger log = LoggerFactory.getLogger(AuthorizeController.class);
    private static final String OAUTH_STATE = "githubOAuthState";

    @Autowired
    private GithubProvider githubProvider;

    @Autowired
    private UserMapper userMapper;

    @Value("${github.client.id}")
    private String clientId;

    @Value("${github.client.secret}")
    private String clientSecret;

    @Value("${github.redirect.uri}")
    private String redirectUri;

    @GetMapping("/login/github")
    public String login(HttpSession session) {
        String state = UUID.randomUUID().toString();
        synchronized (WebUtils.getSessionMutex(session)) {
            session.setAttribute(OAUTH_STATE, state);
        }
        String authorizationUrl = UriComponentsBuilder
                .fromUriString("https://github.com/login/oauth/authorize")
                .queryParam("client_id", clientId)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("scope", "user")
                .queryParam("state", state)
                .build()
                .encode()
                .toUriString();
        return "redirect:" + authorizationUrl;
    }

    @GetMapping("/callback")
    public String callback(@RequestParam(name = "code", required = false) String code,
                           @RequestParam(name = "state", required = false) String state,
                           HttpServletRequest request, RedirectAttributes redirectAttributes) {
        HttpSession session = request.getSession(false);
        if (session == null || !consumeOAuthState(session, state)) {
            log.warn("GitHub OAuth callback has a missing, mismatched, or already used state");
            redirectAttributes.addFlashAttribute("loginError", "登录请求已失效，请重新点击登录。");
            return "redirect:/";
        }

        if (code == null || code.isBlank()) {
            redirectAttributes.addFlashAttribute("loginError", "GitHub 未返回授权码，请重新登录。");
            return "redirect:/";
        }

        AccessTokenDTO accessTokenDTO = new AccessTokenDTO();
        accessTokenDTO.setClient_id(clientId);
        accessTokenDTO.setClient_secret(clientSecret);
        accessTokenDTO.setCode(code);
        accessTokenDTO.setRedirect_uri(redirectUri);

        try {
            String accessToken = githubProvider.getAccessToken(accessTokenDTO);
            GithubUser user = githubProvider.getUser(accessToken);
            saveUserOnLogin(user);
            request.changeSessionId();
            session.setAttribute("user", user);
            log.info("GitHub user: {}", JSON.toJSONString(user, SerializerFeature.WriteMapNullValue));
        } catch (DataAccessException ex) {
            log.warn("Could not save GitHub user ({}).", ex.getClass().getSimpleName());
            redirectAttributes.addFlashAttribute("loginError", "用户信息保存失败，请重试。");
        } catch (IOException ex) {
            log.warn("GitHub OAuth callback failed ({}): {}", ex.getClass().getSimpleName(), ex.getMessage());
            redirectAttributes.addFlashAttribute("loginError", "GitHub 登录失败，请重试。");
        }
        return "redirect:/";
    }

    private synchronized void saveUserOnLogin(GithubUser githubUser) {
        long now = System.currentTimeMillis();
        User user = new User();
        user.setAccountId(githubUser.getId().toString());
        user.setName(githubUser.getDisplayName());
        user.setBio(githubUser.getBio());
        user.setToken(UUID.randomUUID().toString());
        user.setGmtCreate(now);
        user.setGmtModified(Math.toIntExact(now / 1000));
        userMapper.saveOnLogin(user);
    }

    private boolean consumeOAuthState(HttpSession session, String state) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (state == null || !state.equals(session.getAttribute(OAUTH_STATE))) {
                return false;
            }

            session.removeAttribute(OAUTH_STATE);
            return true;
        }
    }
}

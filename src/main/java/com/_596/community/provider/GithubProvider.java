package com._596.community.provider;

import com._596.community.dto.AccessTokenDTO;
import com._596.community.dto.GithubUser;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.JSONObject;
import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class GithubProvider {
    private final OkHttpClient client = new OkHttpClient();
    private final OkHttpClient tokenClient = client.newBuilder()
            .retryOnConnectionFailure(false)
            .build();

    public String getAccessToken(AccessTokenDTO accessTokenDTO) throws IOException {
        FormBody formBody = new FormBody.Builder()
                .add("client_id", accessTokenDTO.getClient_id())
                .add("client_secret", accessTokenDTO.getClient_secret())
                .add("code", accessTokenDTO.getCode())
                .add("redirect_uri", accessTokenDTO.getRedirect_uri())
                .build();

        Request request = new Request.Builder()
                .url("https://github.com/login/oauth/access_token")
                .header("Accept", "application/json")
                .post(formBody)
                .build();

        JSONObject result = executeJson(tokenClient, request, JSONObject.class, "token");
        String token = result.getString("access_token");
        if (token == null || token.isBlank()) {
            String error = result.getString("error");
            if ("incorrect_client_credentials".equals(error)
                    || "redirect_uri_mismatch".equals(error)
                    || "bad_verification_code".equals(error)) {
                throw new IOException("GitHub rejected the token request (" + error + ")");
            }
            throw new IOException("GitHub did not return an access token");
        }
        return token;
    }

    public GithubUser getUser(String accessToken) throws IOException {
        Request request = new Request.Builder()
                .url("https://api.github.com/user")
                .header("Authorization", "Bearer " + accessToken)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "596-community")
                .get()
                .build();

        GithubUser user = executeJson(client, request, GithubUser.class, "user profile");
        if (user.getId() == null) {
            throw new IOException("GitHub did not return a user ID");
        }
        return user;
    }

    private <T> T executeJson(OkHttpClient httpClient, Request request, Class<T> responseType, String operation) throws IOException {
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("GitHub " + operation + " request failed (HTTP " + response.code() + ")");
            }

            ResponseBody body = response.body();
            T result = JSON.parseObject(body.string(), responseType);
            if (result == null) {
                throw new IOException("GitHub " + operation + " response was empty");
            }
            return result;
        } catch (JSONException ex) {
            throw new IOException("GitHub " + operation + " response was not valid JSON", ex);
        }
    }
}

package com._596.community.dto;

import java.io.Serializable;

public class GithubUser implements Serializable {
    private static final long serialVersionUID = 1L;

    private String name;
    private String login;
    private Long id;
    private String bio;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDisplayName() {
        return name == null || name.isBlank() ? login : name;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }
}

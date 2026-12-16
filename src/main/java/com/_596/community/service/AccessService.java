package com._596.community.service;

import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AccessService {
    private final Set<String> admins;
    private final UserMapper users;

    public AccessService(@Value("${community.admin-ids:}") String ids, UserMapper users) {
        this.users = users;
        admins = Arrays.stream(ids.split(",")).map(String::strip)
                .filter(id -> id.matches("[0-9]+")).collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAdmin(String account) {
        return admins.contains(account);
    }

    public record Viewer(int id, boolean admin) {
        public void requireAdmin() {
            if (!admin) throw new PageException(ErrorCode.FORBIDDEN);
        }
    }

    public Viewer viewer(String account) {
        var member = users.member(account);
        if (member == null || member.banned()) return null;
        return new Viewer(member.id(), isAdmin(account));
    }
}

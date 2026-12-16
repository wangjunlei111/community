package com._596.community.service;

import com._596.community.mapper.TagMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TagService {
    private final TagMapper mapper;

    public Map<String,List<String>> groups() {
        Map<String,List<String>> result = new LinkedHashMap<>();
        for (var tag : mapper.catalog()) {
            result.computeIfAbsent(tag.category(), k -> new ArrayList<>()).add(tag.name());
        }
        return result;
    }

    public static List<String> split(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split("[,，]")).map(String::strip).filter(s -> !s.isEmpty()).distinct().toList();
    }

    public String toggle(String raw, String name) {
        var selected = new ArrayList<>(split(raw));
        if (!selected.remove(name) && selected.size() < 5) selected.add(name);
        return String.join(",", selected);
    }

    public String normalize(String raw) {
        if (raw == null || raw.isBlank()) return "";
        var names = new TreeMap<String,String>(String.CASE_INSENSITIVE_ORDER);
        mapper.catalog().forEach(tag -> names.put(tag.name(), tag.name()));
        var selected = new LinkedHashSet<String>();
        for (String name : split(raw)) {
            if (!names.containsKey(name)) throw new IllegalArgumentException("请从标签库选择标签，无法识别 " + name);
            selected.add(names.get(name));
        }
        if (selected.size() > 5) throw new IllegalArgumentException("最多选择 5 个标签。");
        return String.join(",", selected);
    }

    public void replace(long id, String tags) {
        mapper.clear(id);
        link(id, tags);
    }

    void link(long id, String tags) {
        var names = split(tags);
        if (!names.isEmpty()) mapper.link(id, names);
    }
}

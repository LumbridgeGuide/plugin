package com.lumbridgeguide.gear.data;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PluginGearData {
    private String id;
    private String name;
    private List<Integer> itemIds;
    private Map<String, Integer> equipment;
    private List<Integer> inventory;
    private List<Integer> runePouch;
}

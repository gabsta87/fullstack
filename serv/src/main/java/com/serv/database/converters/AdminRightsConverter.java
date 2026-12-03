package com.serv.database.converters;

import com.serv.common.AdminRight;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Admin rights stored as a comma-separated list ("MODERATION,SITE"). NULL is kept apart from "" (no right):
 * NULL marks an admin created before the rights existed (see Admin#effectiveRights). Unknown names are ignored.
 */
@Converter
public class AdminRightsConverter implements AttributeConverter<Set<AdminRight>, String> {

    @Override
    public String convertToDatabaseColumn(Set<AdminRight> rights) {
        if (rights == null) return null;
        return rights.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
    }

    @Override
    public Set<AdminRight> convertToEntityAttribute(String value) {
        if (value == null) return null;
        Set<AdminRight> rights = EnumSet.noneOf(AdminRight.class);
        Arrays.stream(value.split(",")).map(String::trim).forEach(name -> {
            for (AdminRight right : AdminRight.values()) {
                if (right.name().equals(name)) rights.add(right);
            }
        });
        return rights;
    }
}

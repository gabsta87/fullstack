package com.serv.requests.admin;

import com.serv.common.AdminRight;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;

/** The full new set of rights of an admin (empty: reading the dashboard only). */
public record AdminRightsUpdate(@NotNull @Size(max = 4) Set<AdminRight> rights) {
}

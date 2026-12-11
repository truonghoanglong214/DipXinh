package com.dipxinh.identity.internal.web.dto;

public record UpdateMemberRequest(
    String status,
    String roleCode
) {}

package com.sabueso.core.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class AuditLogDTO {

    private Long id;
    private String traceId;
    private LocalDateTime createdAt;
    private String code;
    private String endpoint;
    private String headers;
    private String request;
    private String response;
    private String message;

}

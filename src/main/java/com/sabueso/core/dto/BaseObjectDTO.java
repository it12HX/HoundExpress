package com.sabueso.core.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;

import java.io.Serializable;
import java.time.LocalDateTime;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Builder
public class BaseObjectDTO<T> implements Serializable {

    private String traceId;
    private String code;
    private String message;
    private LocalDateTime date;
    private Integer status;
    private T data;

    @JsonIgnore
    private Object request;
    @JsonIgnore
    private String endpoint;
    @JsonIgnore
    private String headers;
    @JsonIgnore
    private T dataRequest;
}

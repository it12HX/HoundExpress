package com.sabueso.core.audit;

import com.sabueso.core.dto.BaseObjectDTO;
import org.springframework.http.ResponseEntity;
import reactor.core.publisher.Mono;

public interface AuditService {
    <T> Mono<ResponseEntity<BaseObjectDTO<T>>> saveAudit(BaseObjectDTO<T> auditData);
}


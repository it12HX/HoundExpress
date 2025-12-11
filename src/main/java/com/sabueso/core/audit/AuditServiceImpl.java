package com.sabueso.core.audit;

import com.sabueso.core.dto.BaseObjectDTO;
import com.sabueso.core.dto.AuditLogDTO;
import com.sabueso.core.fetcher.Fetcher;
import com.sabueso.core.util.Mapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.http.ResponseEntity;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;

/**
 * Implementación del servicio de auditoría encargado de registrar
 * información detallada de las peticiones procesadas por los microservicios.
 *
 * <p>Este servicio NO persiste datos directamente en base de datos.</p>
 * <p>En su lugar, delega el almacenamiento al microservicio de base
 * de datos (<b>msvc-db</b>) enviando los registros mediante peticiones
 * HTTP reactivas utilizando {@link Fetcher}.</p>
 *
 * <p>La auditoría recolecta información como:</p>
 * <ul>
 *     <li>Trace ID</li>
 *     <li>Código y mensaje de respuesta</li>
 *     <li>Headers</li>
 *     <li>Endpoint solicitado</li>
 *     <li>Request serializado</li>
 *     <li>Response serializado</li>
 *     <li>Fecha de creación</li>
 * </ul>
 *
 * <p>El servicio garantiza que, independientemente de si la auditoría
 * pudo ser o no almacenada, el flujo reactivo continúa sin interrumpirse.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditServiceImpl implements AuditService {

    private final Fetcher fetcher;

    /**
     * URL base del microservicio de base de datos.
     *
     * <p>Puede configurarse en <b>application.yml</b>:</p>
     *
     * <pre>
     * sabueso:
     *   db:
     *     url: http://localhost:4350
     * </pre>
     *
     * <p>Valor por defecto: <b>lb://msvc-db</b> (Load Balancer / Eureka)</p>
     */
    @Value("${sabueso.db.url:lb://msvc-db}")
    private String dbServiceUrl;

    /**
     * Envía información de auditoría al microservicio de base de datos.
     *
     * <p>Este método recibe un {@link BaseObjectDTO} que contiene datos relevantes
     * de la petición y respuesta original, los serializa a un objeto
     * {@link AuditLogDTO} y lo envía mediante una petición HTTP POST.</p>
     *
     * <p>El método siempre regresa un {@link ResponseEntity} conteniendo el mismo
     * {@link BaseObjectDTO} recibido, de modo que la auditoría nunca altera
     * el flujo original del sistema.</p>
     *
     * <p>En caso de error al enviar la auditoría:</p>
     * <ul>
     *     <li>Se registra el error en logs</li>
     *     <li>El flujo continúa sin fallar</li>
     *     <li>Se devuelve igualmente el ResponseEntity original</li>
     * </ul>
     *
     * @param auditData Datos recopilados de la transacción original, nunca nulos.
     * @return Mono que emite un ResponseEntity con el contenido original de auditData.
     */
    @Override
    public <T> Mono<ResponseEntity<BaseObjectDTO<T>>> saveAudit(BaseObjectDTO<T> auditData) {


        if (auditData == null) {
            log.warn("⚠️ Audit data is null, skipping log save.");
            return Mono.empty();
        }

        AuditLogDTO logDto = AuditLogDTO.builder()
                .traceId(auditData.getTraceId())
                .code(auditData.getCode())
                .message(auditData.getMessage())
                .headers(auditData.getHeaders())
                .endpoint(auditData.getEndpoint())
                .request(Mapper.toPrettyJson(auditData.getDataRequest()))
                .response(Mapper.toPrettyJson(auditData))
                .createdAt(LocalDateTime.now())
                .build();

        String targetUrl = dbServiceUrl + "/auditLog/create";

        log.info("📝 Sending audit to {} with traceId={}", targetUrl, auditData.getTraceId());

        return fetcher.post(targetUrl, logDto, null, AuditLogDTO.class)
                .map(resp -> {
                    return ResponseEntity
                            .status(auditData.getStatus())
                            .body(auditData);
                })
                .onErrorResume(e -> {
                    log.error("❌ Error sending audit to microservice-db: {}", e.getMessage(), e);
                    return Mono.just(
                            ResponseEntity
                                    .status(auditData.getStatus())
                                    .body(auditData)
                    );
                });

    }



    /**
     * Método invocado automáticamente después de la construcción del bean.
     * Solo imprime en consola la URL con la que se enlaza el microservicio
     * de base de datos.
     */
    @PostConstruct
    public void init() {
        System.out.println("🔗 [AuditServiceImpl] Connecting to microservice-db at: " + dbServiceUrl);
    }
}

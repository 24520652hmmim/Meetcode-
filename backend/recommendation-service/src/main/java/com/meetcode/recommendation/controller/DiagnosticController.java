package com.meetcode.recommendation.controller;
import com.meetcode.common.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
@RestController @Profile({"local","test"}) public class DiagnosticController {
 public record Ping(String service,String status){}
 @Operation(summary="Local connectivity diagnostic",description="Development only. Does not represent business readiness or authentication.")
 @GetMapping("/api/v1/system/recommendation/ping") public ApiResponse<Ping> ping(HttpServletRequest request){return ApiResponse.ok(new Ping("recommendation-service","UP"),(UUID)request.getAttribute(CorrelationIds.HEADER));}
}

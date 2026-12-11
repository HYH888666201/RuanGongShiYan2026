package edu.studytime.common;
import org.springframework.web.bind.annotation.*;import java.util.Map;
@RestController
public class HealthController {
 @GetMapping("/api/v1/health") ApiResponse<?> health(){return ApiResponse.ok(Map.of("status","UP","scope","member-A-baseline"));}
}

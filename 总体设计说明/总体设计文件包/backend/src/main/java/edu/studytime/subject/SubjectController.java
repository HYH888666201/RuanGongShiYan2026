package edu.studytime.subject;
import edu.studytime.common.*; import jakarta.validation.Valid; import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity; import org.springframework.web.bind.annotation.*; import java.util.Map;
@RestController @RequestMapping("/api/v1")
public class SubjectController {
 private final SubjectMapper subjects;public SubjectController(SubjectMapper subjects){this.subjects=subjects;}
 public record Create(@NotBlank @Size(max=60)String name){}
 public record Edit(@NotBlank @Size(max=60)String name,@NotNull Boolean enabled,@NotNull @Min(0)Integer version){}
 @GetMapping("/subjects") ApiResponse<?> list(){return ApiResponse.ok(subjects.enabled());}
 @GetMapping("/admin/subjects") ApiResponse<?> all(){return ApiResponse.ok(subjects.all());}
 @PostMapping("/admin/subjects") ResponseEntity<?> create(@Valid @RequestBody Create b){subjects.create(b.name().strip());return ResponseEntity.status(201).body(ApiResponse.ok(Map.of("name",b.name().strip())));}
 @PutMapping("/admin/subjects/{id}") ApiResponse<?> edit(@PathVariable long id,@Valid @RequestBody Edit b){
  if(subjects.byId(id)==null)throw new ApiException(404,"NOT_FOUND","科目不存在");
  if(subjects.update(id,b.name().strip(),b.enabled(),b.version())!=1)throw new ApiException(409,"VERSION_CONFLICT","科目已被其他请求修改，请刷新");
  return ApiResponse.ok(subjects.byId(id));
 }
}

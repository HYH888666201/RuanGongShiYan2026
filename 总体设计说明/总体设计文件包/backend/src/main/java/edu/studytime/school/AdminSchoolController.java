package edu.studytime.school;
import edu.studytime.common.*;import jakarta.validation.Valid;import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.transaction.annotation.Transactional;import java.util.*;
@RestController @RequestMapping("/api/v1/admin")
public class AdminSchoolController {
 private final JdbcTemplate db; public AdminSchoolController(JdbcTemplate db){this.db=db;}
 public record ClassBody(@NotBlank @Size(max=80) String name){}
 public record Assignment(@NotNull Long classId){}
 public record Grants(@NotNull @Size(max=100) List<@NotNull Long> classIds){}
 @GetMapping("/accounts") ApiResponse<?> accounts(){return ApiResponse.ok(db.queryForList("SELECT id,username,role,display_name AS displayName FROM app_user ORDER BY id"));}
 @GetMapping("/classes") ApiResponse<?> classes(){return ApiResponse.ok(db.queryForList("SELECT id,name FROM class_group ORDER BY id"));}
 @PostMapping("/classes") @Transactional ApiResponse<?> create(@Valid @RequestBody ClassBody b){
  db.queryForObject("SELECT id FROM app_user WHERE role='ADMIN' ORDER BY id LIMIT 1 FOR UPDATE",Long.class);
  long id=db.queryForObject("SELECT COALESCE(MAX(id),0)+1 FROM class_group",Long.class);
  db.update("INSERT INTO class_group(id,name) VALUES(?,?)",id,b.name().strip());return ApiResponse.ok(Map.of("id",id));
 }
 @PutMapping("/classes/{id}") ApiResponse<?> rename(@PathVariable long id,@Valid @RequestBody ClassBody b){if(db.update("UPDATE class_group SET name=? WHERE id=?",b.name().strip(),id)==0)throw new ApiException(404,"CLASS_NOT_FOUND","班级不存在");return ApiResponse.ok(null);}
 private void requireUser(long id,String role){if(db.queryForObject("SELECT COUNT(*) FROM app_user WHERE id=? AND role=?",Integer.class,id,role)==0)throw new ApiException(404,"USER_NOT_FOUND","该角色用户不存在");}
 private void requireClass(long id){if(db.queryForObject("SELECT COUNT(*) FROM class_group WHERE id=?",Integer.class,id)==0)throw new ApiException(404,"CLASS_NOT_FOUND","班级不存在");}
 @PutMapping("/students/{id}/class") @Transactional ApiResponse<?> assign(@PathVariable long id,@Valid @RequestBody Assignment b){
  requireUser(id,"STUDENT");requireClass(b.classId());db.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE",Long.class,id);
  db.update("DELETE FROM student_class WHERE student_id=?",id);db.update("INSERT INTO student_class VALUES(?,?)",id,b.classId());return ApiResponse.ok(null);
 }
 @PutMapping("/teachers/{id}/classes") @Transactional ApiResponse<?> grants(@PathVariable long id,@Valid @RequestBody Grants b){
  requireUser(id,"TEACHER");for(long c:b.classIds())requireClass(c);db.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE",Long.class,id);
  db.update("DELETE FROM teacher_class WHERE teacher_id=?",id);for(long c:new TreeSet<>(b.classIds()))db.update("INSERT INTO teacher_class VALUES(?,?)",id,c);return ApiResponse.ok(null);
 }
}

package edu.studytime.school;
import edu.studytime.account.CurrentUser;import edu.studytime.common.ApiResponse;
import org.springframework.security.core.Authentication;import org.springframework.web.bind.annotation.*;import java.util.Map;
@RestController @RequestMapping("/api/v1/teacher/classes")
public class SchoolController {
 private final SchoolMapper schools;private final CurrentUser current;private final TeacherAccessPolicy policy;
 public SchoolController(SchoolMapper schools,CurrentUser current,TeacherAccessPolicy policy){this.schools=schools;this.current=current;this.policy=policy;}
 @GetMapping ApiResponse<?> list(Authentication a){return ApiResponse.ok(schools.classes(current.require(a).id()));}
 @GetMapping("/{id}/statistics-access") ApiResponse<?> eligibility(Authentication a,@PathVariable long id){
  var c=policy.authorized(current.require(a).id(),id);return ApiResponse.ok(Map.of("classId",c.id(),"studentCount",c.studentCount(),"allowed",c.studentCount()>=5,"reason",c.studentCount()>=5?"ALLOWED":"CLASS_TOO_SMALL"));
 }
}

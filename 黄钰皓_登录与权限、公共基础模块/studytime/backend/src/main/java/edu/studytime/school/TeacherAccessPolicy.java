package edu.studytime.school;
import edu.studytime.common.ApiException;import org.springframework.stereotype.Service;
@Service
public class TeacherAccessPolicy {
 private final SchoolMapper schools; public TeacherAccessPolicy(SchoolMapper schools){this.schools=schools;}
 public SchoolMapper.ClassRow authorized(long teacherId,long classId){
  if(schools.authorized(teacherId,classId)==0)throw new ApiException(403,"FORBIDDEN_CLASS","无权访问该班级");
  var row=schools.byId(classId);if(row==null)throw new ApiException(404,"NOT_FOUND","班级不存在");return row;
 }
 // 成员C每个教师统计接口都必须调用，不能仅依赖前端隐藏。
 public SchoolMapper.ClassRow requireStatistics(long teacherId,long classId){
  var c=authorized(teacherId,classId);if(c.studentCount()<5)throw new ApiException(403,"CLASS_TOO_SMALL","班级学生不足5人，不展示学习统计");return c;
 }
}

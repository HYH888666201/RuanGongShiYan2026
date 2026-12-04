package edu.studytime.school;
import org.apache.ibatis.annotations.*;import java.util.List;
@Mapper
public interface SchoolMapper {
 record ClassRow(Long id,String name,long studentCount){}
 @Select("SELECT c.id,c.name,(SELECT COUNT(*) FROM student_class sc JOIN app_user u ON u.id=sc.student_id AND u.role='STUDENT' WHERE sc.class_id=c.id) AS student_count FROM class_group c JOIN teacher_class tc ON tc.class_id=c.id WHERE tc.teacher_id=#{id} ORDER BY c.id") List<ClassRow> classes(long id);
 @Select("SELECT COUNT(*) FROM teacher_class WHERE teacher_id=#{teacherId} AND class_id=#{classId}") int authorized(@Param("teacherId")long teacherId,@Param("classId")long classId);
 @Select("SELECT c.id,c.name,(SELECT COUNT(*) FROM student_class sc JOIN app_user u ON u.id=sc.student_id AND u.role='STUDENT' WHERE sc.class_id=c.id) AS student_count FROM class_group c WHERE c.id=#{id}") ClassRow byId(long id);
}

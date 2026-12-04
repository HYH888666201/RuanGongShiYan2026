package edu.studytime.account;
import java.util.*; import org.apache.ibatis.annotations.*;
@Mapper
public interface AccountMapper {
 record UserRow(Long id,String username,String passwordHash,String role,String displayName,String alias,boolean enabled){}
 record FocusGate(Long id,String status){}
 @Select("SELECT id,username,password_hash,role,display_name,alias,enabled FROM app_user WHERE username=#{username}") UserRow byUsername(String username);
 @Select("SELECT id,username,password_hash,role,display_name,alias,enabled FROM app_user WHERE id=#{id}") UserRow byId(long id);
 @Select("SELECT id,status FROM focus_session WHERE user_id=#{id} AND status IN ('RUNNING','PAUSED','WAIT_RATING') ORDER BY id DESC LIMIT 1") FocusGate activeFocus(long id);
 @Update("UPDATE app_user SET alias=#{alias},alias_sort_key=#{sortKey} WHERE id=#{id} AND role='STUDENT'") int changeAlias(@Param("id")long id,@Param("alias")String alias,@Param("sortKey")String sortKey);
 @Select("SELECT c.id,c.name FROM class_group c JOIN student_class sc ON sc.class_id=c.id WHERE sc.student_id=#{id}") Map<String,Object> studentClass(long id);
}

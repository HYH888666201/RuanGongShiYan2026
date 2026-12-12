package edu.studytime.subject;
import org.apache.ibatis.annotations.*;import java.util.List;
@Mapper
public interface SubjectMapper {
 record SubjectRow(Long id,String name,boolean enabled,int version){}
 @Select("SELECT id,name,enabled,version FROM subject WHERE enabled=TRUE ORDER BY id") List<SubjectRow> enabled();
 @Select("SELECT id,name,enabled,version FROM subject ORDER BY id") List<SubjectRow> all();
 @Select("SELECT id,name,enabled,version FROM subject WHERE id=#{id}") SubjectRow byId(long id);
 @Insert("INSERT INTO subject(name,enabled,version) VALUES(#{name},TRUE,0)") int create(String name);
 @Update("UPDATE subject SET name=#{name},enabled=#{enabled},version=version+1 WHERE id=#{id} AND version=#{version}")
 int update(@Param("id")long id,@Param("name")String name,@Param("enabled")boolean enabled,@Param("version")int version);
}

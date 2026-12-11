package edu.studytime.cloud;

import java.time.Instant;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** cloud_request_nonce：内部接口防重放（服务身份 + nonce 唯一，至少保留 10 分钟）。 */
@Mapper
public interface NonceMapper {

    @Insert("INSERT INTO cloud_request_nonce(service_id, nonce, created_at) "
            + "VALUES(#{serviceId}, #{nonce}, #{createdAt})")
    int insert(@Param("serviceId") String serviceId, @Param("nonce") String nonce,
               @Param("createdAt") Instant createdAt);

    @Delete("DELETE FROM cloud_request_nonce WHERE created_at < #{cutoff}")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}

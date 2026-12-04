package edu.studytime.common;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.slf4j.Logger; import org.slf4j.LoggerFactory;
@RestControllerAdvice
public class ErrorAdvice {
 private static final Logger log=LoggerFactory.getLogger(ErrorAdvice.class);
 @ExceptionHandler(ApiException.class)
 ResponseEntity<?> business(ApiException e) { return ResponseEntity.status(e.status).body(ApiResponse.error(e.code,e.getMessage())); }
 @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
 ResponseEntity<?> input(Exception e) { return ResponseEntity.badRequest().body(ApiResponse.error("BAD_REQUEST","请检查输入格式、长度及必填项")); }
 @ExceptionHandler(DuplicateKeyException.class)
 ResponseEntity<?> duplicate(DuplicateKeyException e) { return ResponseEntity.status(409).body(ApiResponse.error("DUPLICATE_VALUE","名称或化名已存在，请更换")); }
 @ExceptionHandler(Exception.class)
 ResponseEntity<?> other(Exception e) { log.error("接口处理失败",e); return ResponseEntity.internalServerError().body(ApiResponse.error("INTERNAL_ERROR","服务处理失败，请稍后重试")); }
}

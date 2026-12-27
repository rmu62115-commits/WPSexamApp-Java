package cn.campus.exam;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.http.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import java.util.Map;

class Failure extends RuntimeException {
    final int status;
    Failure(int status,String message) {super(message);this.status=status;}
    static void check(boolean ok,String reason){if(!ok)throw new Failure(400,reason);}
    static void allowed(boolean ok){if(!ok)throw new Failure(403,"当前账号无权执行此操作");}
    static <T> T found(T obj){if(obj==null)throw new Failure(404,"未找到相关记录");return obj;}
    static String field(String s,String label,int limit){
        s=s==null?"":s.strip();
        check(!s.isBlank() && s.length()<=limit && s.chars().noneMatch(Character::isISOControl),
                label+"不能为空且不能超过 "+limit+" 个字符");
        return s;
    }
}

@RestControllerAdvice
class FailureAdvice {
    @ExceptionHandler(Failure.class)
    ResponseEntity<?> failure(Failure e){ return ResponseEntity.status(e.status).body(Map.of("message",e.getMessage())); }
    @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,ServletRequestBindingException.class})
    ResponseEntity<?> input(){return ResponseEntity.badRequest().body(Map.of("message","参数缺失或格式不正确"));}
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<?> size(){return ResponseEntity.status(413).body(Map.of("message","单个文件不能超过 20 MiB"));}
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> conflict(){return ResponseEntity.status(409).body(Map.of("message","账号或记录已存在，请重新检查"));}
}

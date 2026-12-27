package cn.campus.exam;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.*;
import static cn.campus.exam.Grader.*;

public final class Models {
    private Models() {}
    public static class User {
        public String username, name, clazz, role;
        public Long seenAt;
        public boolean online;
        @JsonIgnore public String passwordHash;
        @JsonIgnore public boolean isStudent(){return "STUDENT".equals(role);}
        @JsonIgnore public boolean isTeacher(){return "TEACHER".equals(role);}
    }
    public static class Bank {
        public long id;
        public String name;
        public boolean hasMaterials;
        public List<Rule> rules;
        @JsonIgnore public String rulesJson;
        @JsonIgnore public byte[] materials;
    }
    public static class Exam {
        public long id, bankId, startAt, createdAt;
        public String title, clazz, bankName, notice, mode;
        public boolean closed;
        @JsonInclude(JsonInclude.Include.NON_NULL) public Boolean received;
        public int minutes, total, count, submitted, active;
        public double average;
        public Set<String> modules;
        public Attempt myAttempt;
        public List<Rule> rules;
        public long now;
        @JsonIgnore public String rulesJson;
    }
    public static class Attempt {
        public long id, examId, startedAt, deadline;
        public Long submittedAt;
        public String status,clientMode;
        public Integer score;
        public boolean auto;
        @JsonIgnore public String username, token, itemsJson, logs;
        @JsonIgnore public byte[] answer;
    }
    public record Result(Attempt attempt, Exam exam, User user, List<Item> items, String logs, boolean late) {}
    public record Row(User user,Attempt attempt,Map<String,Integer> parts,Integer rank,boolean late){}
    public record Miss(String label,String type,int count){}
    public record Monitor(Exam exam,List<Row> rows,double average,double passRate,double excellentRate,List<Miss> errors){}
    public record Start(Attempt attempt,Exam exam,String token,long now){}
    public record Account(String username,String name,String clazz,String role,String password){}
    public record Receipt(List<Long> ids){}
    public record Publish(String title,String clazz,int minutes,int total,long bankId,String notice,long startAt,
                          String mode,List<String> recipients){
        public Publish(String title,String clazz,int minutes,int total,long bankId,String notice,long startAt){
            this(title,clazz,minutes,total,bankId,notice,startAt,"BROADCAST",List.of());
        }
    }
}

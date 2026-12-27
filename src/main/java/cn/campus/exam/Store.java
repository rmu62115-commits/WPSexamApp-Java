package cn.campus.exam;

import org.apache.ibatis.annotations.*;
import java.util.*;
import static cn.campus.exam.Models.*;

@Mapper
public interface Store {
    @Select("select * from people where username=#{username} and role in ('STUDENT','TEACHER')") User user(String username);
    @Select("select count(*)>0 from people where username=#{username}") boolean userExists(String username);
    @Select("select username,name,clazz,role from people where role in ('STUDENT','TEACHER') order by role,clazz,username") List<User> users();
    @Select("select distinct clazz from people where role='STUDENT' order by clazz") List<String> classes();
    @Select("select count(*) from people where role in ('STUDENT','TEACHER')") int userCount();
    @Insert("insert into people(username,name,clazz,role,password_hash) values (#{username},#{name},#{clazz},#{role},#{passwordHash})")
    void addUser(User user);
    @Update("update people set password_hash=#{hash} where username=#{username}")
    void changePassword(String username,String hash);
    @Select("select id,name,rules_json,materials is not null has_materials from banks where deleted=false order by id") List<Bank> banks();
    @Select("select id,name,rules_json,materials is not null has_materials from banks where id=#{id} and deleted=false") Bank bank(long id);
    @Select("select id,name,rules_json from banks where id=#{id} and deleted=false for update") Bank lockBank(long id);
    @Select("select id,materials from banks where id=#{id} and deleted=false") Bank materials(long id);
    @Update("update banks set deleted=true where id=#{id} and deleted=false") int deleteBank(long id);
    // A published paper keeps its original materials even when its bank leaves the library.
    @Select("select b.id,b.materials from exams e join banks b on b.id=e.bank_id where e.id=#{id} and e.practice_id is null")
    Bank examMaterials(long id);
    @Insert("insert into banks(name,rules_json,materials) values (#{name},#{rulesJson},#{materials})")
    @Options(useGeneratedKeys=true,keyProperty="id") void addBank(Bank bank);

    @Insert("""
        insert into exams(title,clazz,bank_id,bank_name,minutes,total,notice,start_at,created_at,rules_json,mode)
        values(#{title},#{clazz},#{bankId},#{bankName},#{minutes},#{total},#{notice},#{startAt},#{createdAt},#{rulesJson},#{mode})
        """)
    @Options(useGeneratedKeys=true,keyProperty="id") void addExam(Exam exam);
    @Insert("""
        <script>
        insert into roster(exam_id,username,name,clazz)
        select #{examId},username,name,clazz from people where clazz=#{clazz} and role='STUDENT'
        <if test="recipients != null">
            and username in
            <foreach collection="recipients" item="name" open="(" separator="," close=")">#{name}</foreach>
        </if>
        </script>
        """)
    int snapshot(long examId,String clazz,Set<String> recipients);
    @Select("select username from roster where exam_id=#{id}") Set<String> recipients(long id);
    @Update("""
        <script>
        update roster set seen_at=#{now} where username=#{username} and seen_at is null
        and exam_id in (select id from exams where closed=false and practice_id is null and id in
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>)
        </script>
        """)
    int markReceived(String username,Set<Long> ids,long now);
    @Select("select username,name,clazz,seen_at,'STUDENT' role from roster where exam_id=#{examId} order by username")
    List<User> roster(long examId);
    @Select("select seen_at is not null from roster where exam_id=#{id} and username=#{username}")
    Boolean receiptStatus(long id,String username);
    @Select("select * from exams where id=#{id} and practice_id is null") Exam exam(long id);
    @Update("update exams set closed=true where id=#{id} and practice_id is null") int close(long id);
    @Select("""
        select e.*, case when recipient.username is not null then recipient.seen_at is not null end received,
        (select count(*) from roster r where r.exam_id=e.id) as count,
        (select count(*) from attempts a where a.exam_id=e.id and a.submitted_at is not null) submitted,
        (select count(*) from attempts a where a.exam_id=e.id and a.submitted_at is null and a.deadline>#{now}) active,
        (select coalesce(round(avg(a.score),1),0) from attempts a where a.exam_id=e.id) average
        from exams e left join roster recipient on recipient.exam_id=e.id and recipient.username=#{student}
        where e.practice_id is null and (#{student} is null or recipient.username is not null)
        order by e.id desc
        """)
    List<Exam> exams(@Param("student") String student,@Param("now") long now);
    @Select("select username from people where username=#{username} for update") String lockUser(String username);
    @Select("select id,exam_id,username,started_at,deadline,submitted_at,score,auto,token,client_mode from attempts where exam_id=#{examId} and username=#{username}")
    Attempt attemptOf(long examId,String username);
    @Select("select id,exam_id,username,started_at,deadline,submitted_at,score,auto,items_json,client_mode from attempts where exam_id=#{examId}")
    List<Attempt> attempts(long examId);
    @Select("select id,exam_id,username,started_at,deadline,submitted_at,score,auto,token,items_json,logs,client_mode from attempts where id=#{id}")
    Attempt attempt(long id);
    @Select("select id,answer from attempts where id=#{id} and exam_id in (select id from exams where practice_id is null)") Attempt answer(long id);
    @Insert("insert into attempts(exam_id,username,started_at,deadline,token,client_mode) values(#{examId},#{username},#{startedAt},#{deadline},#{token},#{clientMode})")
    @Options(useGeneratedKeys=true,keyProperty="id") void begin(Attempt attempt);
    @Update("""
        update attempts set submitted_at=#{submittedAt},score=#{score},auto=#{auto},items_json=#{itemsJson},logs=#{logs},answer=#{answer}
        where id=#{id} and submitted_at is null
        """)
    int finish(Attempt a);
    @Update("backup to #{file}") void backup(String file);
}

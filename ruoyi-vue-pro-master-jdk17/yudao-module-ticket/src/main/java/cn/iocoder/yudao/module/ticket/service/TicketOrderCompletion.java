package cn.iocoder.yudao.module.ticket.service;

import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** Read-only schedule-based classification. Payment and physical pickup records remain independent. */
public final class TicketOrderCompletion {
    private TicketOrderCompletion() {}
    private static final String TIME="([01][0-9]|2[0-3]):[0-5][0-9]";
    public static int minutes(int value) { require(value>=1 && value<=1440,"自动完成时长应为1至1440分钟");return value; }
    public static String cutoff(LocalDateTime now,int duration) { return now.minusMinutes(minutes(duration)).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")); }
    public static String dueSql() { return "(performance_date IS NOT NULL AND session_time REGEXP '^"+TIME+"$' AND CONCAT(performance_date,' ',session_time)<=?)"; }
    public static LocalDateTime end(Map<String,Object> order,int duration) {
        minutes(duration);
        String time=string(order,"sessionTime");Object date=order.get("performanceDate");
        if(date==null || !time.matches(TIME))return null;
        try { return LocalDate.parse(date.toString().substring(0,10)).atTime(LocalTime.parse(time)).plusMinutes(duration); }
        catch(DateTimeException|IndexOutOfBoundsException ignored){return null;}
    }
    public static Map<String,Object> decorate(Map<String,Object> order,LocalDateTime now,int duration) {
        var result=new LinkedHashMap<>(order);var end=end(order,duration);
        boolean completed="PAID".equals(order.get("status")) && Set.of("NONE","REJECTED").contains(Objects.toString(order.get("refundStatus"),"NONE")) && end!=null && !now.isBefore(end);
        result.put("displayState",completed?"COMPLETED":order.get("status"));
        if(end!=null)result.put("completionAt",Timestamp.valueOf(end));
        return result;
    }
}

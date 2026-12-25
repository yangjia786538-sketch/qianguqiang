package cn.iocoder.yudao.module.ticket.service;

import jakarta.validation.constraints.*;

public final class TicketRequests {
    public static final String IMAGE_URL = "^$|(?:https://[^\\s]+|http://(?:127\\.0\\.0\\.1|localhost)(?::[0-9]{1,5})?/admin-api/infra/file/[0-9]+/get/[^\\s]+)";
    private TicketRequests() { }

    public record Channel(Long id, @NotBlank @Size(max=60) String name,
            @NotBlank @Pattern(regexp="wx[0-9a-fA-F]{16}") String appid,
            @Size(max=100) @Pattern(regexp="^$|QGQ_WX_SECRET_[A-Z0-9_]+") String secretEnv,
            @Size(max=64) String payAppKey,
            @Size(max=500) @Pattern(regexp=IMAGE_URL) String bannerUrl,
            @Pattern(regexp="#[0-9a-fA-F]{6}") String themeColor, @NotNull Boolean enabled,
            @Size(max=500) @Pattern(regexp=IMAGE_URL) String mapUrl) {
        public Channel(Long id,String name,String appid,String secretEnv,String payAppKey,String bannerUrl,String themeColor,Boolean enabled) {
            this(id,name,appid,secretEnv,payAppKey,bannerUrl,themeColor,enabled,null);
        }
    }

    public record Product(Long id, @NotNull Long channelId, @NotBlank @Size(max=80) String name,
            @Size(max=500) @Pattern(regexp=IMAGE_URL) String coverUrl,
            @NotBlank @Size(max=2000) String description,
            @NotBlank @Size(max=80) String sessionLabel,
            @Min(1) @Max(100000000) int price, @Min(0) int stock, @NotNull Boolean enabled,
            Boolean scheduled, @Size(max=40) String areaName, @Pattern(regexp="张|套") String unit,
            @Min(0) @Max(20) Integer adultCount, @Min(0) @Max(20) Integer discountCount,
            @Size(max=2000) String eligibility, @Size(max=500) String experience,
            @Size(max=500) @Pattern(regexp=IMAGE_URL) String mapUrl,
            @Size(max=500) @Pattern(regexp=IMAGE_URL) String seatMapUrl) {
        public Product(Long id,Long channelId,String name,String coverUrl,String description,String sessionLabel,int price,int stock,Boolean enabled,Boolean scheduled,String areaName,String unit,Integer adultCount,Integer discountCount,String eligibility,String experience) {
            this(id,channelId,name,coverUrl,description,sessionLabel,price,stock,enabled,scheduled,areaName,unit,adultCount,discountCount,eligibility,experience,null,null);
        }
        public Product(Long id,Long channelId,String name,String coverUrl,String description,String sessionLabel,int price,int stock,Boolean enabled) {
            this(id,channelId,name,coverUrl,description,sessionLabel,price,stock,enabled,false,"","张",1,0,"","");
        }
    }

    public record ScheduleBatch(@NotNull Long channelId, @NotNull Long productId,
            @NotBlank String startDate, @NotBlank String endDate,
            @NotEmpty @Size(max=8) java.util.List<@Pattern(regexp="([01][0-9]|2[0-3]):[0-5][0-9]") String> times,
            @NotEmpty java.util.List<@Min(1) @Max(7) Integer> weekdays,
            @Min(1) @Max(100000000) int price, @Min(0) @Max(10000000) int stock,
            @Min(0) @Max(43200) int cutoffMinutes, @NotNull Boolean enabled,
            @NotNull Boolean overwrite) { }

    public record Support(Long id, @NotNull Long channelId, @NotBlank @Size(max=40) String name,
            @NotBlank @Pattern(regexp="PHONE|NATIVE") String kind,
            @NotNull @Size(max=500) String value, @Min(0) int sortOrder, @NotNull Boolean enabled) { }

    public record Login(@NotBlank String appid, @NotBlank @Size(max=256) String code,
                        @PositiveOrZero Long agreementVersion, Boolean accepted) { }
    public record PhoneBind(@NotBlank @Pattern(regexp="wx[0-9a-fA-F]{16}") String appid,
            @NotBlank @Size(max=256) String code, @PositiveOrZero Long agreementVersion, Boolean accepted) { }
    public record Guest(String name,String mobile,String idCard) {
        @Override public String toString() { return "Guest[redacted]"; }
    }
    public record CreateOrder(@NotBlank String appid, @NotNull Long productId,
            @Min(1) @Max(10) int quantity,
            @NotBlank @Pattern(regexp="[a-zA-Z0-9_-]{16,64}") String requestKey,
            @NotBlank @Pattern(regexp="PHONE|ID") String pickupType,
            @NotBlank @Pattern(regexp="[0-9]{5}[0-9Xx]") String pickupSuffix, Long scheduleId, @NotNull @jakarta.validation.Valid Guest guest) {
        public CreateOrder(String appid,Long productId,int quantity,String requestKey,String pickupType,String pickupSuffix,Long scheduleId) {
            this(appid,productId,quantity,requestKey,pickupType,pickupSuffix,scheduleId,null);
        }
        public CreateOrder(String appid,Long productId,int quantity,String requestKey,String pickupType,String pickupSuffix) {
            this(appid,productId,quantity,requestKey,pickupType,pickupSuffix,null,null);
        }
    }
    public record Refund(@NotBlank String id, @NotBlank @Size(max=128) String reason) { }
}

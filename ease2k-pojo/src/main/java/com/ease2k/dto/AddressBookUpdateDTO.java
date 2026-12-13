package com.ease2k.dto;

import lombok.Data;

/** 地址局部更新，用户归属和默认地址由独立业务处理。 */
@Data
public class AddressBookUpdateDTO {
    private Long id;
    private String consignee;
    private String phone;
    private String sex;
    private String provinceCode;
    private String provinceName;
    private String cityCode;
    private String cityName;
    private String districtCode;
    private String districtName;
    private String detail;
    private String label;

    /** null 表示保留原值，空字符串允许清空标签等可选字段。 */
    public boolean hasChanges() {
        return consignee != null || phone != null || sex != null || detail != null || label != null
                || provinceCode != null || provinceName != null || cityCode != null || cityName != null
                || districtCode != null || districtName != null;
    }
}

package com.ease2k.constant;

/**
 * 信息提示常量类
 */
public class MessageConstant {

    public static final String PASSWORD_ERROR = "密码错误";
    public static final String ACCOUNT_NOT_FOUND = "账号不存在";
    public static final String ACCOUNT_LOCKED = "账号被锁定";
    public static final String UNKNOWN_ERROR = "未知错误";
    public static final String USER_NOT_LOGIN = "用户未登录";
    // 分类和套餐关联校验
    public static final String CATEGORY_NOT_FOUND = "分类不存在，请重新选择";
    public static final String DISH_USED_AS_DRINK = "当前菜品被套餐饮品引用，请先调整套餐饮品配置";
    public static final String SETMEAL_EMPTY = "套餐至少包含一道菜品才能启售";
    public static final String SETMEAL_INVALID_DISH = "套餐菜品不能为空且份数必须大于零";
    public static final String SETMEAL_DUPLICATE_DISH = "套餐内不能重复添加同一菜品";
    public static final String CATEGORY_BE_RELATED_BY_SETMEAL = "当前分类关联了套餐,不能删除";
    public static final String CATEGORY_BE_RELATED_BY_DISH = "当前分类关联了菜品,不能删除";
    public static final String SHOPPING_CART_IS_NULL = "购物车数据为空，不能下单";
    // 加购和结算提示中的 %s 由商品名称替换
    public static final String SHOPPING_CART_ITEM_INVALID = "购物车商品或数量无效，请重新添加";

    // 导入条数由购物车服务填入，保持提示与校验上限一致。
    public static final String SHOPPING_CART_IMPORT_LIST_INVALID = "购物袋导入列表不能为空值且最多包含 %s 项";
    public static final String PRODUCT_PRICE_CHANGED = "%s价格已变化，请移除后重新添加";
    public static final String PRODUCT_UNAVAILABLE = "%s已停售或已删除，请移除";
    public static final String DISH_FLAVOR_CONFIG_ERROR = "%s口味配置异常，请联系商家";
    public static final String DISH_FLAVOR_CHANGED = "%s口味已变化，请重新选择";
    public static final String SETMEAL_DRINK_UNAVAILABLE = "套餐饮品已不可用，请重新选择";
    public static final String DISH_OFF_SALE = "该菜品已停售";
    public static final String ADDRESS_BOOK_IS_NULL = "用户地址为空，不能下单";
    public static final String LOGIN_FAILED = "登录失败";
    public static final String UPLOAD_FAILED = "文件上传失败";
    public static final String SETMEAL_ENABLE_FAILED = "套餐内包含未启售菜品，无法启售";
    public static final String PASSWORD_EDIT_FAILED = "密码修改失败";
    public static final String DISH_NOT_FOUND = "菜品不存在";
    public static final String SETMEAL_NOT_FOUND = "套餐不存在";
    public static final String DISH_ON_SALE = "起售中的菜品不能删除";
    public static final String SETMEAL_ON_SALE = "起售中的套餐不能删除";
    public static final String DISH_BE_RELATED_BY_SETMEAL = "当前菜品关联了套餐,不能删除";
    public static final String ORDER_STATUS_ERROR = "订单状态错误";
    public static final String ORDER_NOT_FOUND = "订单不存在";
    public static final String ORDER_SUBMIT_UNAVAILABLE = "订单提交暂不可用";
    public static final String ORDER_PAYMENT_EXPIRED = "订单已超时，无法支付";

    // 重复键提示不返回数据库中的原始字段值。
    public static final String DATA_ALREADY_EXISTS = "数据已存在，请勿重复提交";

    // 订单查询、流转、催单和再来一单
    public static final String ORDER_SEARCH_TIME_RANGE_INVALID = "结束时间不能早于开始时间";
    public static final String ORDER_CONFIRM_NOT_ALLOWED = "只有已支付且待接单的订单可以接单";
    public static final String ORDER_DELIVER_NOT_ALLOWED = "只有已支付且待派送的订单可以派送";
    public static final String ORDER_COMPLETE_NOT_ALLOWED = "只有已支付且派送中的订单可以完成";
    public static final String ORDER_REJECT_NOT_ALLOWED = "只有已支付且待接单的订单可以拒单";
    public static final String ORDER_ADMIN_CANCEL_NOT_ALLOWED = "只有待付款、待派送或派送中的订单可以取消";
    public static final String ORDER_REFUND_NOT_SUPPORTED = "当前支付方式暂不支持退款，订单未取消";
    public static final String ORDER_ID_INVALID = "订单 ID 必须为正整数";
    public static final String ORDER_REASON_REQUIRED = "请输入%s原因";
    public static final String ORDER_REASON_TOO_LONG = "%s原因最多 %d 个字符";
    public static final String ORDER_REMIND_NOT_ALLOWED = "只有已支付且待接单的订单可以催单";
    public static final String ORDER_REMIND_UNAVAILABLE = "催单暂时不可用，请稍后再试";
    public static final String ORDER_REMIND_TOO_FREQUENT = "催单过于频繁，请稍后再试";
    public static final String ORDER_USER_CANCEL_NOT_ALLOWED = "当前订单无法自助取消，请联系商家";
    public static final String ORDER_REPEAT_EMPTY = "该订单暂无可重新添加的商品";
    public static final String ORDER_PAGINATION_INVALID = "分页参数不正确";

    // 管理端分页上限由调用方填入，避免文案重复维护数值。
    public static final String PAGINATION_INVALID = "页码必须大于 0，每页条数必须为 1 至 %s";

    // 购物车、商品、地址和门店状态校验
    public static final String SETMEAL_OFF_SALE = "该套餐已停售";
    public static final String SETMEAL_DRINK_REQUIRED = "请选择在售的套餐饮品";
    public static final String SHOPPING_CART_PRODUCT_ID_REQUIRED = "请填写一个菜品 ID 或套餐 ID";
    public static final String DISH_DELETE_SELECTION_REQUIRED = "请选择要删除的菜品";
    public static final String DISH_STATUS_INVALID = "菜品状态不正确";
    public static final String SETMEAL_DELETE_SELECTION_REQUIRED = "请选择要删除的套餐";
    public static final String SETMEAL_STATUS_INVALID = "套餐状态不正确";
    public static final String ADDRESS_UPDATE_REQUIRED = "请填写需要修改的地址信息";
    public static final String ADDRESS_ID_INVALID = "地址 ID 无效";
    public static final String SHOP_STATUS_INVALID = "营业状态只能为 0 或 1";

    // 员工账号、密码和功能权限
    public static final String EMPLOYEE_NOT_LOGIN = "员工未登录";
    public static final String EMPLOYEE_PASSWORD_SELF_ONLY = "只能修改自己的密码";
    public static final String EMPLOYEE_PASSWORD_TOO_SHORT = "新密码至少需要 %d 个字符";
    public static final String EMPLOYEE_PASSWORD_TOO_LONG = "新密码不能超过 %d 个 UTF-8 字节";
    public static final String EMPLOYEE_PASSWORD_COMPLEXITY_INVALID = "新密码必须包含数字、大写英文字母、小写英文字母和英文标点或符号（如 !、@、#、_）";
    public static final String EMPLOYEE_CURRENT_PASSWORD_ERROR = "当前密码错误";
    public static final String EMPLOYEE_PASSWORD_STATE_CHANGED = "账号状态或密码已变更，请重新登录后再试";
    public static final String EMPLOYEE_STATUS_INVALID = "员工状态只能为 0 或 1";
    public static final String EMPLOYEE_DELETE_ADMIN_ONLY = "只有内置管理员可以删除员工";
    public static final String BUILT_IN_ADMIN_DELETE_FORBIDDEN = "内置管理员账号不能删除";
    public static final String BUILT_IN_ADMIN_UPDATE_FORBIDDEN = "内置管理员账号不能修改或禁用";
    public static final String BUILT_IN_ADMIN_USERNAME_RESERVED = "admin 是内置管理员保留账号";

    // 员工权限校验与管理端访问提示
    public static final String EMPLOYEE_PERMISSIONS_REQUIRED = "请提交权限列表，清空权限时提交空列表";
    public static final String EMPLOYEE_PERMISSION_INVALID = "存在无效的员工权限";
    public static final String ADMIN_OPERATION_BUILT_IN_ONLY = "此操作仅向内置管理员开放";
    public static final String ADMIN_PERMISSION_DENIED = "当前账号没有此功能的权限";

    // 通知查询和标记已读
    public static final String NOTIFICATION_PAGINATION_INVALID = "页码必须大于 0，每页条数必须为 1 至 100";
    public static final String NOTIFICATION_STATUS_INVALID = "通知状态只能为 1（未读）或 2（已读）";
    public static final String NOTIFICATION_IDS_INVALID = "请提供 1 至 100 个有效的通知 ID";

    // 图片配置和上传校验
    public static final String IMAGE_PUBLIC_URL_INVALID = "图片访问地址必须是有效的 HTTP 或 HTTPS 地址";
    public static final String IMAGE_UPLOAD_REQUIRED = "请选择要上传的图片";
    public static final String IMAGE_FORMAT_UNSUPPORTED = "请选择 JPEG 或 PNG 图片";
    public static final String IMAGE_DIMENSIONS_EXCEEDED = "图片单边不能超过 4096 像素，总像素不能超过 1200 万";
    public static final String IMAGE_UNREADABLE = "图片无法读取，请更换后重试";

    // 网页与小程序配对和会话校验
    public static final String SHA_256_UNAVAILABLE = "SHA-256 unavailable";
    public static final String H5_PAIR_CODE_GENERATION_FAILED = "暂时无法生成配对码，请稍后重试";
    public static final String H5_PAIR_MINI_PROGRAM_LOGIN_REQUIRED = "请先登录小程序";
    public static final String H5_PAIR_CODE_EXPIRED_OR_USED = "配对码已过期或已使用，请在网页重新生成";
    public static final String H5_PAIR_INVALIDATED = "配对已失效，请重新生成配对码";
    public static final String H5_SESSION_RATE_LIMITED = "会话请求过于频繁，请一分钟后重试";
    public static final String H5_PAIR_CODE_INVALID = "请输入网页显示的 8 位配对码";

    // HTTP 请求失败原因
    public static final String HTTP_GET_FAILED = "HTTP GET 请求失败，状态码 %d";
    public static final String HTTP_GET_URI_INVALID = "HTTP GET 请求地址无效";
}

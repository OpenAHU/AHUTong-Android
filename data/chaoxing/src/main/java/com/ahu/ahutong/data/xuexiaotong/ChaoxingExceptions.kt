package com.ahu.ahutong.data.xuexiaotong

import java.io.IOException

/** 命中学习通风控（HTTP 202 或跳转 antispiderShowVerify）。 */
class ChaoxingRiskControlException(message: String) : IOException(message)

/** 请求被带回学习通登录页：会话已失效，整批同步应中断而不是当成空结果。 */
class ChaoxingLoginExpiredException(message: String) : IOException(message)

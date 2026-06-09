package com.popko.damaihook;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Base64;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPOutputStream;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class DamaiObserverHook implements IXposedHookLoadPackage {

    private static final String TAG = "DamaiLsposed";
    private static final String TARGET_PACKAGE = "cn.damai";
    private static final String TARGET_PROCESS = TARGET_PACKAGE;

    private static final String TARGET_PRICE = "看台880元";
    private static final String TARGET_QUANTITY = "2";
    private static final Set<String> TARGET_USERS =
//            new HashSet<>(Arrays.asList("尚洁", "朱湉湉"));
            new HashSet<>(Arrays.asList("苏雅彤", "周雅薇"));

    private static final ProductData PRODUCT_DATA = new ProductData();

    private static volatile boolean foundFlag = false;

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
        if (!TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }

        XposedBridge.log("attached package=" + lpparam.packageName);
//        if (!TARGET_PROCESS.equals(lpparam.processName)) {
//            XposedBridge.log("skip process, only run in " + TARGET_PROCESS);
//            return;
//        }

        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Context context = (Context) param.args[0];
                ClassLoader loader = context.getClassLoader();

//                hookActivityShow();
                patchSpdy(loader);
//                hookTicketSelect(loader);
//                startMainLoop(loader);
            }
        });
    }

    private void startMainLoop(final ClassLoader classLoader) {
        Thread loopThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!bought) {
                    try {
                        mainLoop(classLoader);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + ": mainLoop failed\n" + t);
                    }

                    try {
                        Thread.sleep(3000L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        XposedBridge.log("main loop interrupted, exit");
                        return;
                    }
                }
            }
        }, "DamaiHookMainLoop");
        loopThread.setDaemon(true);

        XposedBridge.log("script started, while loop every 3 seconds");
        loopThread.start();
    }

//报错 [mtopResponse]MtopResponse[ api=mtop.damai.wireless.user.customerlist.get,v=2.0,retCode=ANDROID_SYS_MTOP_APICALL_ASYNC_TIMEOUT,retMsg=服务竟然出错了,
//    private void startMainLoop(final ClassLoader classLoader) {
//        XposedBridge.log("script started, loop every 3 seconds via Handler");
//        Handler mainHandler = new Handler(Looper.getMainLooper());
//
//        Runnable loopTask = new Runnable() {
//            @Override
//            public void run() {
//                if (bought) return; // 退出条件
//
//                try {
//                    mainLoop(classLoader);
//                } catch (Throwable t) {
//                    XposedBridge.log("mainLoop failed: " + t);
//                }
//
//                // 只要还没买到，就安排 3000 毫秒后再次执行自己
//                if (!bought) {
//                    mainHandler.postDelayed(this, 3000L);
//                }
//            }
//        };
//
//        // 启动第一次执行
//        mainHandler.post(loopTask);
//    }


    private void mainLoop(ClassLoader classLoader) {
            if (PRODUCT_DATA.skuId != null) {
                if (PRODUCT_DATA.identityList == null) {
                    requestCustomerList(classLoader);
                }else {
                    mtopRequestMock(classLoader);
                }
            } else {
                XposedBridge.log("ticket select not ready [PRODUCT_DATA]" + PRODUCT_DATA);
            }
    }

    private void patchSpdy(ClassLoader classLoader) {
        try {
            Class<?> switchConfigClass = XposedHelpers.findClass("mtopsdk.mtop.global.SwitchConfig", classLoader);
            Object config = XposedHelpers.callStaticMethod(switchConfigClass, "getInstance");
            XposedHelpers.callMethod(config, "setGlobalSpdySwitchOpen", false);
            XposedBridge.log("setGlobalSpdySwitchOpen(false)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": patchSpdy failed\n" + t);
        }
    }

    private void hookTicketSelect(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "cn.damai.commonbusiness.seatbiz.sku.qilin.bean.SpecialResultBean",
                    classLoader,
                    "getResult",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object result = param.getResult();
                            if (result == null) {
                                XposedBridge.log("SpecialResultBean.getResult() no result");
                                return;
                            }
                            try {
                                XposedBridge.log("parse SpecialResultBean.getResult()");
                                JSONObject sku = new JSONObject(result.toString());
                                JSONObject itemBasicInfo = sku.getJSONObject("itemBasicInfo");
                                JSONObject perform = sku.getJSONObject("perform");
                                JSONArray skuList = perform.getJSONArray("skuList");

                                String title = itemBasicInfo.optString("itemTitle");
                                String startTime = itemBasicInfo.optString("sellingStartTime");

                                String skuId = null;
                                for (int i = 0; i < skuList.length(); i++) {
                                    JSONObject skuItem = skuList.getJSONObject(i);
                                    if (TARGET_PRICE.equals(skuItem.optString("priceName"))) {
                                        skuId = skuItem.optString("skuId");
                                        break;
                                    }
                                }

                                PRODUCT_DATA.itemId = itemBasicInfo.optString("itemId", null);
                                PRODUCT_DATA.quantity = TARGET_QUANTITY;
                                PRODUCT_DATA.skuId = skuId;
                                PRODUCT_DATA.signKey = itemBasicInfo.optString("t", null);

                                XposedBridge.log( title + " " + startTime + " " + TARGET_QUANTITY + "*" + TARGET_PRICE + " -> " + PRODUCT_DATA);
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + ": parseSkuResult failed\n" + t);
                            }
                        }
                    }
            );
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookTicketSelect failed\n" + t);
        }
    }

    private void requestCustomerList(ClassLoader classLoader) {
        XposedBridge.log("try requestCustomerList");
        try {
            JSONObject data = new JSONObject();
            Class<?> loginManagerProxy = XposedHelpers.findClass("com.alibaba.pictures.cornerstone.proxy.LoginManagerProxy", classLoader);
            Object loginManager = XposedHelpers.getStaticObjectField(loginManagerProxy, "INSTANCE");
            Object loginkey = XposedHelpers.callMethod(loginManager, "getLoginKey");

            data.put("loginkey", loginkey);
            data.put("platform", "271");
            data.put("comboChannel", "1");

            Class<?> mtopRequestClass = XposedHelpers.findClass("mtopsdk.mtop.domain.MtopRequest", classLoader);
            Object mtopRequest = XposedHelpers.newInstance(mtopRequestClass);
            XposedHelpers.callMethod(mtopRequest, "setApiName", "mtop.damai.wireless.user.customerlist.get");
            XposedHelpers.callMethod(mtopRequest, "setData", data.toString());
            XposedHelpers.callMethod(mtopRequest, "setNeedEcode", false);
            XposedHelpers.callMethod(mtopRequest, "setNeedSession", false);
            XposedHelpers.callMethod(mtopRequest, "setVersion", "2.0");

            Class<?> mtopBusinessClass = XposedHelpers.findClass("com.taobao.tao.remotebusiness.MtopBusiness", classLoader);
            Object mtopBusiness = XposedHelpers.callStaticMethod(mtopBusinessClass, "build", mtopRequest);
            Class<?> methodEnumClass = XposedHelpers.findClass("mtopsdk.mtop.domain.MethodEnum", classLoader);
            Object postEnum = XposedHelpers.getStaticObjectField(methodEnumClass, "POST");
            XposedHelpers.callMethod(mtopBusiness, "reqMethod", postEnum);
            XposedHelpers.callMethod(mtopBusiness, "setCustomDomain", "mtop.damai.cn");
            Object mtopResponse = XposedHelpers.callMethod(mtopBusiness, "syncRequest");
            XposedHelpers.callMethod(mtopResponse, "setSupportStreamJson", true);
            XposedBridge.log("[mtopResponse]"+mtopResponse);
            Object fastJsonObject = XposedHelpers.callMethod(mtopResponse, "getOriginFastJsonObject");
            if (fastJsonObject == null) {
                XposedBridge.log("customer list response is null");
                return;
            }

            JSONObject responseJson = new JSONObject(fastJsonObject.toString());
            JSONArray resultArray = responseJson
                    .getJSONObject("data")
                    .getJSONArray("result");

            JSONArray identityList = new JSONArray();
            for (int i = 0; i < resultArray.length(); i++) {
                JSONObject user = resultArray.getJSONObject(i);
                if (TARGET_USERS.contains(user.optString("name"))) {
                    identityList.put(user.optString("identityHash"));
                }
            }

            PRODUCT_DATA.identityList = identityList.toString();
            XposedBridge.log("identityList=" + PRODUCT_DATA.identityList);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": requestCustomerList failed\n" + t);
        }
    }

    private void mtopRequestMock(ClassLoader classLoader) {
        XposedBridge.log(TAG + ":=========== MtopRequest_mock loop request");
        XposedBridge.log(TAG + ": productData=" + PRODUCT_DATA);
        try {
            Object orderBuildRequest = buildOrderBuildRequest(classLoader);
            JSONObject orderBuildResponse = startRequestAndGetJson(classLoader, orderBuildRequest);

            Object orderCreateRequest = buildOrderCreateRequest(classLoader, orderBuildResponse);
            JSONObject orderCreateResponse = startRequestAndGetJson(classLoader, orderCreateRequest);
            if (orderCreateResponse != null) {
                bought_info = orderCreateResponse.toString();
                XposedBridge.log(TAG + ": order.create finished");
                //{"api":"mtop.damai.trade.order.create","data":{"bizOrderId":"","buyerNumId":"0","clientPayScenario":"0","feature":{},"partSuccess":"false","resultType":"0","secrityPay":"false","simplePay":"false","useSimplePayForH5":"false"},"ret":["B-00203-200-407::抢票人数太多啦，继续尝试别放弃"],"v":"1.0"}
                String doneText = "抢票人数太多啦";
                if(!orderCreateResponse.toString().contains(doneText)){
                    bought = true;
                }
            }else{
                XposedBridge.log(TAG + ": orderCreateResponse is null");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": mtopRequestMock failed\n" + t);
        }
    }

    private Object baseRequest(
            ClassLoader classLoader,
            String apiName,
            String dataJson
    ) {
        try {
            Class<?> mtopRequestClass = XposedHelpers.findClass("mtopsdk.mtop.domain.MtopRequest", classLoader);
            Object mtopRequest = XposedHelpers.newInstance(mtopRequestClass);
            XposedHelpers.callMethod(mtopRequest, "setApiName", apiName);
            XposedHelpers.callMethod(mtopRequest, "setData", dataJson);
            XposedHelpers.callMethod(mtopRequest, "setNeedEcode", true);
            XposedHelpers.callMethod(mtopRequest, "setNeedSession", true);
            XposedHelpers.callMethod(mtopRequest, "setVersion", "1.0");
            XposedBridge.log(TAG + ": baseRequest " + apiName + " data=" + dataJson);
            return mtopRequest;
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": baseRequest failed for " + apiName + "\n" + t);
            return null;
        }
    }

    private Object buildOrderBuildRequest(ClassLoader classLoader) {
        try {
            JSONObject exParams = new JSONObject();
            exParams.put("UMPCHANNEL_DM", "10001");
            exParams.put("UMPCHANNEL_TPP", "50053");
            exParams.put("atomSplit", "1");
            exParams.put("channel", "damai_app");
            exParams.put("coVersion", "2.0");
            exParams.put("coupon", "true");
            exParams.put("initIdHashNoList", PRODUCT_DATA.identityList);
            exParams.put("joinRateLimit", 0);
            exParams.put("pioneer", "1");
            exParams.put("quickSeatSelection", "0");
            exParams.put("seatInfo", "");
            exParams.put("signKey", PRODUCT_DATA.signKey);
            exParams.put("subChannel", "");
            exParams.put("umpChannel", "10001");
            exParams.put("websiteLanguage", "zh_CN");

            JSONObject data = new JSONObject();
            data.put("buyNow", "true");
            data.put(
                    "buyParam",
                    PRODUCT_DATA.itemId + "_" + PRODUCT_DATA.quantity + "_" + PRODUCT_DATA.skuId
            );
            data.put("exParams", exParams.toString());
            return baseRequest(classLoader, "mtop.damai.trade.order.build", data.toString());
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": buildOrderBuildRequest failed\n" + t);
            return null;
        }
    }

    private String gzipToBase64(String input) {
        try {
            byte[] inputBytes = input.getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream byteStream = new ByteArrayOutputStream(inputBytes.length);
            GZIPOutputStream gzipStream = new GZIPOutputStream(byteStream);
            gzipStream.write(inputBytes, 0, inputBytes.length);
            gzipStream.close();
            byte[] compressed = byteStream.toByteArray();
            byteStream.close();
            return Base64.encodeToString(compressed, Base64.DEFAULT);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": gzipToBase64 failed\n" + t);
            return null;
        }
    }

    private Object buildOrderCreateRequest(ClassLoader classLoader, JSONObject buildResponseJson) {
        try {
            JSONObject dataObj = buildResponseJson.optJSONObject("data");
            if (dataObj == null || dataObj.length() == 0) {
                XposedBridge.log(TAG + ": order.build response data is empty");
                return null;
            }

            JSONObject endpoint = dataObj.optJSONObject("endpoint");
            JSONObject data = dataObj.optJSONObject("data");
            JSONObject hierarchy = dataObj.optJSONObject("hierarchy");
            JSONObject linkage = dataObj.optJSONObject("linkage");

            if (endpoint == null || data == null || hierarchy == null || linkage == null) {
                XposedBridge.log(TAG + ": order.build response missing required nodes");
                return null;
            }

            JSONObject dataFiltered = new JSONObject();
            JSONArray dataNames = data.names();
            if (dataNames != null) {
                for (int i = 0; i < dataNames.length(); i++) {
                    String key = dataNames.optString(i);
                    JSONObject item = data.optJSONObject(key);
                    if (item != null && "true".equals(item.optString("submit"))) {
                        dataFiltered.put(key, item);
                    }
                }
            }

            JSONObject linkageFiltered = new JSONObject();
            JSONObject linkageCommonFiltered = new JSONObject();
            JSONObject linkageCommon = linkage.optJSONObject("common");
            if (linkageCommon != null) {
                linkageCommonFiltered.put("submitParams", linkageCommon.opt("submitParams"));
                linkageCommonFiltered.put("validateParams", linkageCommon.opt("validateParams"));
                linkageCommonFiltered.put("compress", linkageCommon.opt("compress"));
            }
            linkageFiltered.put("common", linkageCommonFiltered);
            linkageFiltered.put("signature", linkage.opt("signature"));

            JSONObject hierarchyFiltered = new JSONObject();
            hierarchyFiltered.put("structure", hierarchy.opt("structure"));

            JSONObject filtered = new JSONObject();
            filtered.put("data", dataFiltered);
            filtered.put("endpoint", endpoint);
            filtered.put("hierarchy", hierarchyFiltered);
            filtered.put("linkage", linkageFiltered);

            XposedBridge.log(TAG + ": filtered=" + filtered);

            String params = gzipToBase64(filtered.toString());
            if (params == null) {
                return null;
            }

            JSONObject requestData = new JSONObject();
            requestData.put("feature", "{\"gzip\":\"true\"}");
            requestData.put("params", params);
            return baseRequest(classLoader, "mtop.damai.trade.order.create", requestData.toString());
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": buildOrderCreateRequest failed\n" + t);
            return null;
        }
    }

    private JSONObject startRequestAndGetJson(ClassLoader classLoader, Object mtopRequest) {
        try {
            Class<?> mtopBusinessClass = XposedHelpers.findClass("com.taobao.tao.remotebusiness.MtopBusiness", classLoader);
            Object mtopBusiness = XposedHelpers.callStaticMethod(mtopBusinessClass, "build", mtopRequest);

            XposedHelpers.callMethod(mtopBusiness, "useWua");

            Class<?> methodEnumClass = XposedHelpers.findClass("mtopsdk.mtop.domain.MethodEnum", classLoader);
            Object postEnum = XposedHelpers.getStaticObjectField(methodEnumClass, "POST");

            XposedHelpers.callMethod(mtopBusiness, "reqMethod", postEnum);
            XposedHelpers.callMethod(mtopBusiness, "setCustomDomain", "mtop.damai.cn");
            XposedHelpers.callMethod(mtopBusiness, "setBizId", 24);
            XposedHelpers.callMethod(mtopBusiness, "setErrorNotifyAfterCache", true);

            Object mtopResponse = XposedHelpers.callMethod(mtopBusiness, "syncRequest");
            XposedHelpers.callMethod(mtopResponse, "setSupportStreamJson", true);
            Object fastJsonObject = XposedHelpers.callMethod(mtopResponse, "getOriginFastJsonObject");
            if (fastJsonObject == null) {
                XposedBridge.log(TAG + ": startRequestAndGetJson got null response");
                return null;
            }

            String responseText = fastJsonObject.toString();
            XposedBridge.log(TAG + ": response=" + responseText);
            return new JSONObject(responseText);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": startRequestAndGetJson failed\n" + t);
            return null;
        }
    }
    private void hookActivityShow() {
        // Hook Activity 的 onResume 方法（确保 View 树已准备好）
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                Activity activity = (Activity) param.thisObject;

                // 1. 精准过滤：只在 SKU（选票/场次）页面注入
                String currentActivityName = activity.getClass().getName();
                if (!currentActivityName.equals("cn.damai.commonbusiness.seatbiz.sku.qilin.ui.NcovSkuActivity")) {
                    return;
                }

                // 获取顶层视图
                ViewGroup decorView = (ViewGroup) activity.getWindow().getDecorView();

                // 防重复注入 (Tag名字稍微改了一下，防止与其他页面的冲突)
                if (decorView.findViewWithTag("MySkuFloatText") != null) return;

                // 2. 创建你的文本控件
                final TextView floatText = new TextView(activity);
                floatText.setTag("MySkuFloatText");
                floatText.setTextColor(Color.BLACK);
                floatText.setTextSize(16);
                floatText.setBackgroundColor(Color.parseColor("#88000000")); // 半透明黑底
                // 让文本支持多行，方便显示更多 SKU 信息
                floatText.setSingleLine(false);

                // 设置布局参数（右上角）
                FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                layoutParams.gravity = Gravity.TOP | Gravity.END;
                layoutParams.topMargin = 200; // 稍微往下一点，避开大麦自身的顶部导航栏

                decorView.addView(floatText, layoutParams);

                // ==========================================
                // 3. 核心：实现每秒无痕刷新（零新增线程）
                // ==========================================
                Runnable updateTask = new Runnable() {
                    int seconds = 0;
                    @Override
                    public void run() {
                        // 检查 View 是否还在屏幕上，防止用户退出选票页后内存泄漏
                        if (floatText.getParent() == null) return;

                        seconds++;
                        if(bought){
                            floatText.setText("🎯 抢票成功,停止抢票,请及时支付 "+bought_info);
                        }else{
                            // 更新文本内容
                            floatText.setText("🎯 选票页监控中...\n停留耗时: " + seconds + "s " + bought_info);
                        }

                        // 重点：让这个 View 在 1000 毫秒（1秒）后再次执行自己
                        floatText.postDelayed(this, 1000);
                    }
                };

                // 立即启动第一次任务
                floatText.post(updateTask);
            }
        });
    }


    private static final class ProductData {
        private String itemId;
        private String quantity;
        private String skuId;
        private String signKey;
        private String identityList;

        @Override
        public String toString() {
            return "{"
                    + "\"itemId\":\"" + itemId + "\","
                    + "\"quantity\":\"" + quantity + "\","
                    + "\"skuId\":\"" + skuId + "\","
                    + "\"signKey\":\"" + signKey + "\","
                    + "\"identitylist\":" + identityList
                    + "}";
        }
    }
    private static boolean bought = false;
    private static String bought_info;
}

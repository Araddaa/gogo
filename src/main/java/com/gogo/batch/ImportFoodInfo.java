package com.gogo.batch;

import com.gogo.service.FoodInfoBackfill;

/**
 * 관광공사 음식점 메뉴·영업 정보를 하루 최대 700곳씩 채운다. 서버가 켜져 있으면 FoodInfoBackfillScheduler가 같은 일을 자동으로 한다.
 * 실행: mvn -q compile exec:java "-Dexec.mainClass=com.gogo.batch.ImportFoodInfo" ["-Dexec.args=--dry-run --limit=100"]
 */
public final class ImportFoodInfo {
    public static void main(String[] args) throws Exception {
        boolean dryRun = false;
        int limit = FoodInfoBackfill.DAILY_LIMIT;
        for (String arg : args) {
            if (arg.equals("--dry-run")) dryRun = true;
            else if (arg.matches("--limit=\\d{1,4}")) limit = Integer.parseInt(arg.substring(8));
            else throw new IllegalArgumentException("알 수 없는 옵션: " + arg + " (--dry-run, --limit=N)");
        }
        var result = FoodInfoBackfill.runShared(limit, dryRun);
        System.out.println(result == null ? "다른 서버에서 음식점 메뉴 적재가 이미 실행 중이에요." : (dryRun ? "[dry-run] " : "") + result);
    }
    private ImportFoodInfo() { }
}

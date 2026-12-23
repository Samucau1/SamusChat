package com.chatapp.chatapp_backend;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.sql.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** Optional isolated restore rehearsal. URL and fixed credentials are for a local disposable cluster only. */
@EnabledIfEnvironmentVariable(named="RUN_RELEASE_REHEARSAL",matches="true")
class ReleaseRehearsalPostgresTests {
    Map<String,String> fingerprints(Connection connection)throws Exception {
        var tables=new ArrayList<String>();
        try(var sql=connection.createStatement();var rows=sql.executeQuery("SELECT tablename FROM pg_tables WHERE schemaname='public' AND tablename<>'flyway_schema_history' ORDER BY tablename")){while(rows.next())tables.add(rows.getString(1));}
        var result=new TreeMap<String,String>();
        for(String table:tables){
            if(!table.matches("[a-z_]+"))throw new IllegalArgumentException("Unexpected table name");
            String row="to_jsonb(t)";if(table.equals("servers"))row+=" - ARRAY['space_type','premium_seat_limit','premium_plan']";
            try(var sql=connection.createStatement();var rows=sql.executeQuery("SELECT count(*)||':'||md5(coalesce(string_agg(v::text,',' ORDER BY v::text),'')) FROM (SELECT "+row+" AS v FROM public.\""+table+"\" t) data")) {rows.next();result.put(table,rows.getString(1));}
        }return result;
    }
    @Test void restoredProductionDataSurvivesMigrationToSeventeen()throws Exception {
        String url="jdbc:postgresql://127.0.0.1:15441/samus_release_rehearsal";
        try(var connection=DriverManager.getConnection(url,"audit","audit_test_only")) {
            var before=fingerprints(connection);
            var flyway=Flyway.configure().dataSource(url,"audit","audit_test_only").load();
            assertThat(flyway.info().current().getVersion().toString()).isEqualTo("16");
            flyway.migrate();flyway.validate();
            assertThat(flyway.info().current().getVersion().toString()).isEqualTo("17");
            assertThat(fingerprints(connection)).isEqualTo(before);
            try(var sql=connection.createStatement();var rows=sql.executeQuery("SELECT count(*) FROM servers WHERE space_type<>'COMMUNITY' OR premium_seat_limit<>0 OR premium_plan IS NOT NULL")){rows.next();assertThat(rows.getInt(1)).isZero();}
        }
    }
}

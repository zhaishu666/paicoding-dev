package com.github.paicoding.forum.core.cache;

import com.github.paicoding.forum.core.util.JsonUtil;
import com.google.common.collect.Maps;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.zset.Tuple;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.util.CollectionUtils;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Redis 静态操作工具：封装 RedisTemplate 的 String / Object / Hash / ZSet 等读写、过期与增量操作。
 * 注意：带 keyBytes() 的方法会自动给 key 拼 "pai_" 前缀（setStr/getStr 等），而 setObject/getObject 系列不加前缀，混用会读写到不同的 key。
 *
 * @author XuYifei
 * @date 2024-07-12
 */
public class RedisClient {
    private static final Charset CODE = StandardCharsets.UTF_8;
    private static final String KEY_PREFIX = "pai_";
    private static RedisTemplate<String, Object> template;

    /**
     * 注入静态 RedisTemplate（由 Spring 配置在容器启动时调用，注入后本类其它静态方法才能使用）
     *
     * @param template 已配置好序列化器的 RedisTemplate
     */
    public static void register(RedisTemplate<String, Object> template) {
        RedisClient.template = template;
    }

    /**
     * 参数非空校验，任一参数为 null 时抛出 IllegalArgumentException
     *
     * @param args 待校验的参数
     */
    public static void nullCheck(Object... args) {
        for (Object obj : args) {
            if (obj == null) {
                throw new IllegalArgumentException("redis argument can not be null!");
            }
        }
    }

    /**
     * Redis 命令：SET key value（永久有效，不带过期时间）
     * 走 RedisTemplate 默认序列化器写入对象，且 key 不会加 "pai_" 前缀；
     * 与 setStr/getStr 等走 keyBytes() 的方法不是同一个 key，切勿混用
     *
     * @param key    缓存 key（原样使用）
     * @param object 待写入的值
     */
    public static <T> void setObject(String key, T object){
        template.opsForValue().set(key, object);
    }

    /**
     * Redis 命令：SETEX key seconds value（等价 SET key value EX seconds）
     * 写入对象并同时设置过期时间，key 同样不加 "pai_" 前缀
     *
     * @param key           缓存 key（原样使用）
     * @param object        待写入的值
     * @param expireSeconds 过期时间，单位：秒
     */
    public static <T> void setObjectWithExpire(String key, T object, long expireSeconds){
        template.opsForValue().set(key, object, expireSeconds, TimeUnit.SECONDS);
    }

    /**
     * Redis 命令：GET key（读取 setObject 写入的对象，key 不加 "pai_" 前缀）
     *
     * @param key 缓存 key（原样使用）
     * @return 缓存值，key 不存在返回 null
     */
    public static Object getObject(String key){
        return template.opsForValue().get(key);
    }

    /**
     * Redis 命令：DEL key（删除 setObject 写入的 key，key 不加 "pai_" 前缀）
     *
     * @param key 缓存 key（原样使用）
     */
    public static void delObject(String key){
        template.delete(key);
    }

    /**
     * 缓存值序列化（非 Redis 命令）：把值转成字节数组，String 直接取 UTF-8 字节，其它对象转 JSON 字符串后取字节
     * 与 {@link #toObj(byte[], Class)} 互为反向操作
     *
     * @param val 待序列化的值
     * @param <T> 值类型
     * @return UTF-8 编码的字节数组
     */
    public static <T> byte[] valBytes(T val) {

        if (val instanceof String) {
            return ((String) val).getBytes(CODE);
        } else {
            return JsonUtil.toStr(val).getBytes(CODE);
        }
    }

    /**
     * 生成技术派的缓存 key（非 Redis 命令）：校验非空后拼接 "pai_" 前缀，再按 UTF-8 转成字节数组
     * 本类所有基于 RedisCallback 的方法都会调用它，因此实际落库的 key 都带 "pai_" 前缀
     *
     * @param key 业务 key（不带前缀）
     * @return 带 "pai_" 前缀的 key 字节数组
     */
    public static byte[] keyBytes(String key) {
        nullCheck(key);
        key = KEY_PREFIX + key;
        return key.getBytes(CODE);
    }

    /**
     * 批量生成带 "pai_" 前缀的 key 字节数组，保持与入参相同的顺序
     *
     * @param keys 业务 key 列表
     * @return 与入参顺序一致的 key 字节数组
     */
    public static byte[][] keyBytes(List<String> keys) {
        byte[][] bytes = new byte[keys.size()][];
        int index = 0;
        for (String key : keys) {
            bytes[index++] = keyBytes(key);
        }
        return bytes;
    }

    /**
     * Redis 命令：TTL key，查询 key 的剩余存活时间
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @return 剩余秒数；-1 表示已设置但永不过期，-2 表示 key 不存在
     */
    public static Long ttl(String key) {
        return template.execute((RedisCallback<Long>) con -> con.ttl(keyBytes(key)));
    }

    /**
     * Redis 命令：EXISTS key，判断 key 是否存在
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @return 存在返回 true，不存在返回 false
     */
    public static Boolean exists(String key){
        return template.execute((RedisCallback<Boolean>) con -> con.commands().exists(keyBytes(key)));
    }

    /**
     * Redis 命令：GET key，以字符串形式读取缓存
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @return 缓存字符串，key 不存在返回 null
     */
    public static String getStr(String key) {
        return template.execute((RedisCallback<String>) con -> {
            byte[] val = con.get(keyBytes(key));
            return val == null ? null : new String(val);
        });
    }

    /**
     * Redis 命令：SET key value（不带过期时间，永久有效）
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param value 缓存值
     */
    public static void setStr(String key, String value) {
        template.execute((RedisCallback<Void>) con -> {
            con.set(keyBytes(key), valBytes(value));
            return null;
        });
    }

    /**
     * Redis 命令：DEL key，删除整个 key（不是删除 hash 中的某个 field）
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     */
    public static void del(String key) {
        template.execute((RedisCallback<Long>) con -> con.commands().del(keyBytes(key)));
    }

    /**
     * Redis 命令：EXPIRE key seconds，给已存在的 key 设置过期时间
     *
     * @param key    业务 key（自动加 "pai_" 前缀）
     * @param expire 有效期，单位：秒
     */
    public static void expire(String key, Long expire) {
        template.execute((RedisCallback<Void>) connection -> {
            connection.expire(keyBytes(key), expire);
            return null;
        });
    }

    /**
     * Redis 命令：SETEX key seconds value（等价 SET key value EX seconds），原子地写入并设置过期时间
     *
     * @param key    业务 key（自动加 "pai_" 前缀）
     * @param value  缓存值
     * @param expire 过期时间，单位：秒
     * @return 写入成功返回 true
     */
    public static Boolean setStrWithExpire(String key, String value, Long expire) {
        return template.execute(new RedisCallback<Boolean>() {
            @Override
            public Boolean doInRedis(RedisConnection redisConnection) throws DataAccessException {
                return redisConnection.setEx(keyBytes(key), expire, valBytes(value));
            }
        });
    }

    /**
     * Redis 命令：HGETALL key，读取整个 hash，并把每个 value 反序列化成 clz 类型
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @param clz value 的目标类型（String 直接转，其余按 JSON 解析）
     * @return field → value 的 Map；key 不存在时返回空 Map
     */
    public static <T> Map<String, T> hGetAll(String key, Class<T> clz) {
        Map<byte[], byte[]> records = template.execute((RedisCallback<Map<byte[], byte[]>>) con -> con.hGetAll(keyBytes(key)));
        if (records == null) {
            return Collections.emptyMap();
        }

        Map<String, T> result = Maps.newHashMapWithExpectedSize(records.size());
        for (Map.Entry<byte[], byte[]> entry : records.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }

            result.put(new String(entry.getKey()), toObj(entry.getValue(), clz));
        }
        return result;
    }

    /**
     * Redis 命令：HGET key field，读取 hash 中单个 field 的值
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param field hash 的 field 名
     * @param clz   value 的目标类型
     * @return field 对应的值，key 或 field 不存在返回 null
     */
    public static <T> T hGet(String key, String field, Class<T> clz) {
        return template.execute((RedisCallback<T>) con -> {
            byte[] records = con.hashCommands().hGet(keyBytes(key), valBytes(field));
            if (records == null) {
                return null;
            }

            return toObj(records, clz);
        });
    }

    /**
     * Redis 命令：HINCRBY key field increment，对 hash 中指定 field 做整数自增（cnt 可为负数实现自减）
     * field 不存在时以 0 为初值累加，常用于计数器
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param filed hash 的 field 名
     * @param cnt   自增步长
     * @return 自增后的值
     */
    public static Long hIncr(String key, String filed, Integer cnt) {
        return template.execute((RedisCallback<Long>) con -> con.hIncrBy(keyBytes(key), valBytes(filed), cnt));
    }

    /**
     * Redis 命令：HDEL key field，删除 hash 中的指定 field
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param field hash 的 field 名
     * @return field 原本存在并删除成功返回 true，否则 false
     */
    public static <T> Boolean hDel(String key, String field) {
        return template.execute(new RedisCallback<Boolean>() {
            @Override
            public Boolean doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.hDel(keyBytes(key), valBytes(field)) > 0;
            }
        });
    }

    /**
     * Redis 命令：HSET key field value，写入或覆盖 hash 中的单个 field
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param field hash 的 field 名
     * @param ans   field 的值（对象会序列化为 JSON）
     * @return 新建 field 返回 true，覆盖已有 field 返回 false
     */
    public static <T> Boolean hSet(String key, String field, T ans) {
        return template.execute(new RedisCallback<Boolean>() {
            @Override
            public Boolean doInRedis(RedisConnection redisConnection) throws DataAccessException {
                return redisConnection.hSet(keyBytes(key), valBytes(field), valBytes(ans));
            }
        });
    }

    /**
     * Redis 命令：HMSET key field1 value1 field2 value2 ...，批量写入 hash 的多个 field
     *
     * @param key    业务 key（自动加 "pai_" 前缀）
     * @param fields field → value 的映射
     */
    public static <T> void hMSet(String key, Map<String, T> fields) {
        Map<byte[], byte[]> val = Maps.newHashMapWithExpectedSize(fields.size());
        for (Map.Entry<String, T> entry : fields.entrySet()) {
            val.put(valBytes(entry.getKey()), valBytes(entry.getValue()));
        }
        template.execute((RedisCallback<Object>) connection -> {
            connection.hMSet(keyBytes(key), val);
            return null;
        });
    }

    /**
     * Redis 命令：HMGET key field1 field2 ...，批量读取 hash 中多个 field 的值
     * 注意：不存在的 field 也会以 null 为值放进返回的 Map，调用方需自行判空
     *
     * @param key    业务 key（自动加 "pai_" 前缀）
     * @param fields 要读取的 field 列表
     * @param clz    value 的目标类型
     * @return field → value 的 Map（与入参 fields 一一对应）
     */
    public static <T> Map<String, T> hMGet(String key, final List<String> fields, Class<T> clz) {
        return template.execute(new RedisCallback<Map<String, T>>() {
            @Override
            public Map<String, T> doInRedis(RedisConnection connection) throws DataAccessException {
                byte[][] f = new byte[fields.size()][];
                IntStream.range(0, fields.size()).forEach(i -> f[i] = valBytes(fields.get(i)));
                List<byte[]> ans = connection.hMGet(keyBytes(key), f);
                Map<String, T> result = Maps.newHashMapWithExpectedSize(fields.size());
                IntStream.range(0, fields.size()).forEach(i -> {
                    result.put(fields.get(i), toObj(ans.get(i), clz));
                });
                return result;
            }
        });
    }

    /**
     * Redis 命令：SISMEMBER key member，判断 member 是否在 set 中
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param value 待判断的成员
     * @return 在集合中返回 true，否则 false
     */
    public static <T> Boolean sIsMember(String key, T value) {
        return template.execute(new RedisCallback<Boolean>() {
            @Override
            public Boolean doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.sIsMember(keyBytes(key), valBytes(value));
            }
        });
    }

    /**
     * Redis 命令：SMEMBERS key，返回 set 的全部成员
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @param clz 成员的目标类型
     * @return 成员集合；key 不存在时返回空 Set
     */
    public static <T> Set<T> sGetAll(String key, Class<T> clz) {
        return template.execute(new RedisCallback<Set<T>>() {
            @Override
            public Set<T> doInRedis(RedisConnection connection) throws DataAccessException {
                Set<byte[]> set = connection.sMembers(keyBytes(key));
                if (CollectionUtils.isEmpty(set)) {
                    return Collections.emptySet();
                }
                return set.stream().map(s -> toObj(s, clz)).collect(Collectors.toSet());
            }
        });
    }

    /**
     * Redis 命令：SADD key member，向 set 中添加成员（天然去重）
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @param val 待添加的成员
     * @return 新增成功返回 true，成员已存在返回 false
     */
    public static <T> boolean sPut(String key, T val) {
        return template.execute(new RedisCallback<Long>() {
            @Override
            public Long doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.sAdd(keyBytes(key), valBytes(val));
            }
        }) > 0;
    }

    /**
     * Redis 命令：SREM key member，从 set 中移除指定成员
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @param val 待移除的成员
     */
    public static <T> void sDel(String key, T val) {
        template.execute(new RedisCallback<Void>() {
            @Override
            public Void doInRedis(RedisConnection connection) throws DataAccessException {
                connection.sRem(keyBytes(key), valBytes(val));
                return null;
            }
        });
    }


    /**
     * Redis 命令：ZINCRBY key increment member，对有序集合中指定成员的分数做增量（score 可为负数实现扣分）
     * 成员不存在时以 0 为初值累加后新增
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param value 成员
     * @param score 分数增量
     * @return 更新后的分数
     */
    public static Double zIncrBy(String key, String value, Integer score) {
        return template.execute(new RedisCallback<Double>() {
            @Override
            public Double doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.zIncrBy(keyBytes(key), score, valBytes(value));
            }
        });
    }

    /**
     * 组合查询：ZSCORE key member + ZRANK key member，一次拿到成员的 (排名, 分数)
     * 注意：成员不存在时 zRank 内部会对 null 拆箱，会抛 NullPointerException
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param value 成员
     * @return 左为排名（从 0 开始，升序），右为分数
     */
    public static ImmutablePair<Integer, Double> zRankInfo(String key, String value) {
        double score = zScore(key, value);
        int rank = zRank(key, value);
        return ImmutablePair.of(rank, score);
    }

    /**
     * Redis 命令：ZSCORE key member，读取有序集合中成员的分数
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param value 成员
     * @return 成员的分数；key 或成员不存在返回 null
     */
    public static Double zScore(String key, String value) {
        return template.execute(new RedisCallback<Double>() {
            @Override
            public Double doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.zScore(keyBytes(key), valBytes(value));
            }
        });
    }

    /**
     * Redis 命令：ZRANK key member，获取成员按分数升序的排名（从 0 开始）
     * 注意：成员不存在时 connection.zRank 返回 null，这里直接 .intValue() 会抛 NullPointerException
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param value 成员
     * @return 升序排名，0 为分数最小的成员
     */
    public static Integer zRank(String key, String value) {
        return template.execute(new RedisCallback<Integer>() {
            @Override
            public Integer doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.zRank(keyBytes(key), valBytes(value)).intValue();
            }
        });
    }

//    public static List<ImmutablePair<String, Double>> zTopNScore(String key, int n) {
//        return template.execute(new RedisCallback<List<ImmutablePair<String, Double>>>() {
//            @Override
//            public List<ImmutablePair<String, Double>> doInRedis(RedisConnection connection) throws DataAccessException {
//                Set<RedisZSetCommands.Ty> set = connection.zRangeWithScores(keyBytes(key), -n, -1);
//                if (set == null) {
//                    return Collections.emptyList();
//                }
//                return set.stream()
//                        .map(tuple -> ImmutablePair.of(toObj(tuple.getValue(), String.class), tuple.getScore()))
//                        .sorted((o1, o2) -> Double.compare(o2.getRight(), o1.getRight())).collect(Collectors.toList());
//            }
//        });
//    }
    /**
     * Redis 命令：ZRANGE key -n -1 WITHSCORES，取分数最高的 n 个成员，再按分数降序返回
     * 注意：这里直接用 key.getBytes() 而未走 keyBytes(key)，即 key 没有 "pai_" 前缀，
     * 与 zIncrBy/zScore/zRank 写入的 key 不是同一个，混用会查不到数据
     *
     * @param key 有序集合 key（不加 "pai_" 前缀）
     * @param n   取分数最高的前 n 个
     * @return (成员, 分数) 列表，按分数从高到低排序；集合为空时返回空列表
     */
    public static List<ImmutablePair<String, Double>> zTopNScore(String key, int n) {
        return template.execute(new RedisCallback<List<ImmutablePair<String, Double>>>() {
            @Override
            public List<ImmutablePair<String, Double>> doInRedis(RedisConnection connection) throws DataAccessException {
                Set<Tuple> set = connection.zRangeWithScores(key.getBytes(), -n, -1);
                if (set == null) {
                    return Collections.emptyList();
                }
                return set.stream()
                        .map(tuple -> ImmutablePair.of(tuple.getValue().toString(), tuple.getScore()))
                        .sorted((o1, o2) -> Double.compare(o2.getRight(), o1.getRight())).collect(Collectors.toList());
            }
        });
    }



    /**
     * Redis 命令：LPUSH key value，从列表头部（左侧）插入元素
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @param val 待插入的元素
     * @return 插入后的列表长度
     */
    public static <T> Long lPush(String key, T val) {
        return template.execute(new RedisCallback<Long>() {
            @Override
            public Long doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.lPush(keyBytes(key), valBytes(val));
            }
        });
    }

    /**
     * Redis 命令：RPUSH key value，从列表尾部（右侧）插入元素
     *
     * @param key 业务 key（自动加 "pai_" 前缀）
     * @param val 待插入的元素
     * @return 插入后的列表长度
     */
    public static <T> Long rPush(String key, T val) {
        return template.execute(new RedisCallback<Long>() {
            @Override
            public Long doInRedis(RedisConnection connection) throws DataAccessException {
                return connection.rPush(keyBytes(key), valBytes(val));
            }
        });
    }

    /**
     * Redis 命令：LRANGE key start stop，按下标闭区间读取列表元素（支持负数，-1 表示最后一个）
     * 注意：第三个参数虽命名为 size，实际是 stop 下标而非元素个数
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param start 起始下标（从 0 开始）
     * @param size  结束下标（包含，-1 表示到末尾）
     * @param clz   元素的目标类型
     * @return 元素列表；key 不存在时返回空列表
     */
    public static <T> List<T> lRange(String key, int start, int size, Class<T> clz) {
        return template.execute(new RedisCallback<List<T>>() {

            @Override
            public List<T> doInRedis(RedisConnection connection) throws DataAccessException {
                List<byte[]> list = connection.lRange(keyBytes(key), start, size);
                if (CollectionUtils.isEmpty(list)) {
                    return new ArrayList<>();
                }
                return list.stream().map(k -> toObj(k, clz)).collect(Collectors.toList());
            }
        });
    }

    /**
     * Redis 命令：LTRIM key start stop，只保留 [start, stop] 闭区间内的元素，区间外的全部裁掉
     * 常用于固定长度列表（如保留最近 N 条）
     *
     * @param key   业务 key（自动加 "pai_" 前缀）
     * @param start 保留的起始下标
     * @param size  保留的结束下标（包含）
     */
    public static void lTrim(String key, int start, int size) {
        template.execute(new RedisCallback<Void>() {
            @Override
            public Void doInRedis(RedisConnection connection) throws DataAccessException {
                connection.lTrim(keyBytes(key), start, size);
                return null;
            }
        });
    }

    /**
     * 反序列化（非 Redis 命令）：byte[] 转目标类型，String 直接按 UTF-8 解码，其余按 JSON 解析
     *
     * @param ans 从 Redis 取出的字节数组
     * @param clz 目标类型
     * @return 反序列化后的对象，ans 为 null 时返回 null
     */
    private static <T> T toObj(byte[] ans, Class<T> clz) {
        if (ans == null) {
            return null;
        }

        if (clz == String.class) {
            return (T) new String(ans, CODE);
        }

        return JsonUtil.toObj(new String(ans, CODE), clz);
    }


    /**
     * 获取一个 Redis 管道执行器：先把多条命令 add 进去，最后 execute 一次性批量提交
     *
     * @return 管道执行器
     */
    public static PipelineAction pipelineAction() {
        return new PipelineAction();
    }

    /**
     * Redis 管道（pipeline）执行的封装链路：把多条命令收集起来，最后一次性发送，减少网络往返次数
     */
    public static class PipelineAction {
        private List<Runnable> run = new ArrayList<>();

        private RedisConnection connection;

        /**
         * 追加一条只需 key 的操作（如 DEL / SET 等）
         *
         * @param key  业务 key（执行时自动加 "pai_" 前缀）
         * @param conn 回调：(连接, key 字节数组)，在其中直接调用 connection 的对应命令
         * @return 当前执行器，支持链式调用
         */
        public PipelineAction add(String key, BiConsumer<RedisConnection, byte[]> conn) {
            run.add(() -> conn.accept(connection, RedisClient.keyBytes(key)));
            return this;
        }

        /**
         * 追加一条需要 key + field 的操作（如 HSET / HDEL 等 hash 命令）
         *
         * @param key   业务 key（执行时自动加 "pai_" 前缀）
         * @param field hash 的 field 名
         * @param conn  回调：(连接, key 字节数组, field 字节数组)
         * @return 当前执行器，支持链式调用
         */
        public PipelineAction add(String key, String field, ThreeConsumer<RedisConnection, byte[], byte[]> conn) {
            run.add(() -> conn.accept(connection, RedisClient.keyBytes(key), valBytes(field)));
            return this;
        }

        /**
         * 执行管道中收集的所有命令：底层为 executePipelined，一次网络往返批量发送
         * 注意：这里拿不到每条命令的返回值，且管道不具备事务回滚能力（不等同于 MULTI/EXEC）
         */
        public void execute() {
            template.executePipelined((RedisCallback<Object>) connection -> {
                PipelineAction.this.connection = connection;
                run.forEach(Runnable::run);
                return null;
            });
        }
    }

    /**
     * 三参数函数式接口，仅在 {@link PipelineAction#add(String, String, ThreeConsumer)} 中作为回调使用
     */
    @FunctionalInterface
    public interface ThreeConsumer<T, U, P> {
        void accept(T t, U u, P p);
    }
}

//比较线程标识是否与锁中的标识一致(通过lua脚本来确保释放锁的原子性)
if(redis.call('get',KEYS[1])==ARGV[1]){
    return redis.call('del',KEYS[1])
    }
end
return 0
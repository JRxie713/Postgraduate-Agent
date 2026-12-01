package com.demo.scaffoldbackend.search.canal;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 在全量同步（@Order(1)）之后启动 Canal 增量消费者，避免启动初期重复写入。
 * 增量从 canal-server 当前 binlog 位点开始消费；若需严格不丢数据，生产环境应先启动 canal 订阅再跑全量。
 */
@Component
@Order(2)
public class CanalConsumerBoot implements ApplicationRunner {

    private final CanalConsumer canalConsumer;

    public CanalConsumerBoot(CanalConsumer canalConsumer) {
        this.canalConsumer = canalConsumer;
    }

    @Override
    public void run(ApplicationArguments args) {
        canalConsumer.start();
    }
}

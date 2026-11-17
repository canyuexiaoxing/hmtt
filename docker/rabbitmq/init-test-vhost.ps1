# 为自动化测试准备独立 vhost；不删除、清空或重建开发业务队列。
$ErrorActionPreference = 'Stop'
$testVirtualHost = 'hmtt_test'
$testUser = 'hmtt'
$testContainer = 'hmtt-rabbitmq'

$existingVirtualHosts = @(& docker exec $testContainer rabbitmqctl -q list_vhosts name)
if ($LASTEXITCODE -ne 0) {
    throw 'Cannot read RabbitMQ vhosts. Start hmtt-rabbitmq first.'
}
if ($existingVirtualHosts -notcontains $testVirtualHost) {
    & docker exec $testContainer rabbitmqctl add_vhost $testVirtualHost
    if ($LASTEXITCODE -ne 0) { throw 'Cannot create test vhost.' }
}
& docker exec $testContainer rabbitmqctl set_permissions -p $testVirtualHost $testUser '.*' '.*' '.*'
if ($LASTEXITCODE -ne 0) { throw 'Cannot grant access to test vhost.' }
Write-Output 'RabbitMQ test vhost hmtt_test is ready; development vhost / is unchanged.'

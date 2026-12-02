pipeline {
    agent { label 'ec2-linux' }

    options {
        disableConcurrentBuilds()
    }

    stages {
        stage('Build and JUnit') {
            steps {
                sh 'bash mvnw -B clean verify'
                sh 'bash mvnw -B -f gateway/pom.xml clean verify'
            }
            post {
                always {
                    junit 'target/surefire-reports/TEST-*.xml,gateway/target/surefire-reports/TEST-*.xml'
                }
            }
        }

        stage('Build Docker image') {
            steps {
                sh '''
                    set -eu
                    set -- target/*.jar
                    if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then
                        echo "Expected one executable Spring Boot JAR in target/" >&2
                        exit 1
                    fi
                    mkdir -p target/container
                    cp "$1" target/container/app.jar
                    docker build --tag "taskapi:${GIT_COMMIT}-${BUILD_NUMBER}" .
                    docker build --tag "taskgateway:${GIT_COMMIT}-${BUILD_NUMBER}" gateway
                '''
                archiveArtifacts artifacts: 'target/container/app.jar,gateway/target/taskgateway.jar', fingerprint: true
            }
        }

        stage('Deploy and smoke test') {
            steps {
                withCredentials([file(credentialsId: 'taskapi-compose-env', variable: 'COMPOSE_ENV_FILE')]) {
                    sh '''
                        set +x
                        export APP_IMAGE="taskapi:${GIT_COMMIT}-${BUILD_NUMBER}"
                        export GATEWAY_IMAGE="taskgateway:${GIT_COMMIT}-${BUILD_NUMBER}"
                        bash ci/deploy.sh
                    '''
                }
            }
        }
    }
}

pipeline {
    agent any

    options {
        skipDefaultCheckout()
        disableConcurrentBuilds()
        timeout(time: 25, unit: 'MINUTES')
    }

    environment {
        COMPOSE_PROJECT_NAME = 'foodready-ci'
        ORDER_HTTP_PORT = '18080'
        NOTIFICATION_HTTP_PORT = '18081'
        ORDER_URL = 'http://127.0.0.1:18080'
        NOTIFICATION_URL = 'http://127.0.0.1:18081'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }
        stage('JUnit tests') {
            steps {
                sh 'bash ./mvnw -B -ntp test'
            }
            post {
                always {
                    junit testResults: '**/target/surefire-reports/TEST-*.xml', allowEmptyResults: true
                }
            }
        }
        stage('Package and build images') {
            steps {
                sh 'bash ./mvnw -B -ntp -DskipTests package'
                sh 'docker compose build'
            }
        }
        stage('Deploy to local test') {
            steps {
                sh 'docker compose up -d --no-build --wait --wait-timeout 180'
            }
        }
        stage('Health and smoke test') {
            steps {
                sh 'python3 scripts/smoke.py'
            }
        }
    }

    post {
        failure {
            script {
                if (fileExists('compose.yml')) {
                    sh script: 'docker compose ps -a', returnStatus: true
                    sh script: 'docker compose logs --no-color --tail=80', returnStatus: true
                }
            }
        }
    }
}

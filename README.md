# 🎬 Frames Extractor - Hackathon FIAP 10SOAT

## 📝 Sobre o Projeto

Sistema de extração de frames de vídeos com **processamento em streaming** e upload simultâneo para AWS S3. O projeto utiliza uma arquitetura otimizada que processa frames em tempo real, criando arquivos ZIP e fazendo upload para o bucket enquanto os frames são extraídos.

### 🚀 Principais Funcionalidades

- **Extração de frames** de vídeos MP4/MOV usando FFmpeg
- **Processamento em streaming** - frames são zipados e enviados simultaneamente
- **Upload multipart** para AWS S3 com otimização de performance
- **Integração com SQS** para processamento assíncrono
- **Configuração flexível** de FPS, escala e limite de frames
- **Monitoramento** com métricas Prometheus

### ⚡ Performance Otimizada

O sistema implementa uma arquitetura de **streaming pipeline** que maximiza a performance:

1. **FFmpeg** extrai frames em formato MJPEG
2. **Thread pool** (4 threads) processa simultaneamente:
   - Zip dos frames em tempo real
   - Upload multipart para S3 (8MB por parte)
   - Drenagem de logs de erro
3. **Pipe buffer** (1MB) conecta produção e consumo
4. **Upload paralelo** - não espera o ZIP completo para começar o upload

### 🛠️ Tecnologias

- **Java 21** com Spring Boot 3.4
- **AWS SDK v2** (S3, SQS)
- **FFmpeg** para processamento de vídeo
- **Docker** e **Kubernetes** para deploy
- **LocalStack** para desenvolvimento local
- **Prometheus** para métricas

### 📋 Pré-requisitos

- **Java 21+**
- **Maven 3.6+**
- **Docker** e **Docker Compose**
- **FFmpeg** instalado no sistema
- **Git**

### 🚀 Como Executar

```bash
# 1. Clone o repositório
git clone <repo-url>
cd frames-extractor

# 2. Suba o LocalStack (AWS local)
docker-compose up -d

# 3. Execute a aplicação
./mvnw spring-boot:run
```

### ⚙️ Configuração

Configure as variáveis de ambiente:

```bash
FRAMES_FPS=5              # Frames por segundo
FRAMES_SCALE=640          # Largura dos frames
FRAMES_MAX=500            # Máximo de frames
FFMPEG_TIMEOUT=180        # Timeout em segundos
AWS_ENDPOINT=http://localhost:4566  # LocalStack
```

### 📊 Monitoramento

- **Health Check**: `http://localhost:8090/actuator/health`
- **Métricas**: `http://localhost:8090/actuator/prometheus`
- **API Docs**: `http://localhost:8090/swagger-ui.html`

### 🏗️ Arquitetura

```
SQS → FrameExtractor → FFmpeg → ZIP Stream → S3 Upload → SQS (completion)
```

O sistema processa vídeos de forma assíncrona, garantindo alta throughput e baixa latência através do processamento em streaming.

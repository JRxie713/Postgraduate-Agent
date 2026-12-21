package com.demo.scaffoldbackend.mock.controller;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.mock.dto.MockPaperSaveDTO;
import com.demo.scaffoldbackend.mock.service.MockPaperAdminService;
import com.demo.scaffoldbackend.mock.service.MockPaperImportService;
import com.demo.scaffoldbackend.mock.vo.MockPaperAdminVO;
import com.demo.scaffoldbackend.mock.vo.MockPaperDetailVO;
import com.demo.scaffoldbackend.mock.vo.MockPaperImportVO;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 教师端独立模考试卷管理：新建、组卷、编辑、发布、下架、删除。
 *
 * <p>接口前缀：/api/mock/admin/papers，要求 mock:manage 权限（教师/管理员）。</p>
 */
@RestController
@RequestMapping("/api/mock/admin/papers")
@PreAuthorize("hasAuthority('mock:manage')")
public class MockPaperAdminController {

    private final MockPaperAdminService adminService;
    private final MockPaperImportService importService;

    public MockPaperAdminController(MockPaperAdminService adminService,
                                    MockPaperImportService importService) {
        this.adminService = adminService;
        this.importService = importService;
    }

    /** 全部试卷（含草稿与已下架） */
    @GetMapping
    public Result<List<MockPaperAdminVO>> list() {
        return Result.success(adminService.list());
    }

    /** 试卷详情（含题目、答案与解析） */
    @GetMapping("/{id}")
    public Result<MockPaperDetailVO> detail(@PathVariable Integer id) {
        return Result.success(adminService.detail(id));
    }

    /** 新建试卷：默认 DRAFT，不进入学生端列表 */
    @PostMapping
    public Result<MockPaperDetailVO> create(@Valid @RequestBody MockPaperSaveDTO dto) {
        return Result.success(adminService.create(dto));
    }

    /** 上传 Word/PDF/txt 试卷，自动拆成题目草稿（只回填编辑器，不入库） */
    @PostMapping(value = "/parse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<MockPaperImportVO> parse(@RequestParam("file") MultipartFile file) {
        return Result.success(importService.parse(file));
    }

    /** 编辑试卷与题目；已有模考记录的试卷不允许改题 */
    @PutMapping("/{id}")
    public Result<MockPaperDetailVO> update(@PathVariable Integer id, @Valid @RequestBody MockPaperSaveDTO dto) {
        return Result.success(adminService.update(id, dto));
    }

    /** 发布：状态改为 ENABLED，学生端可见并可开考 */
    @PostMapping("/{id}/publish")
    public Result<MockPaperDetailVO> publish(@PathVariable Integer id) {
        return Result.success(adminService.publish(id));
    }

    /** 下架：状态改为 DISABLED，学生端不可开考 */
    @PostMapping("/{id}/unpublish")
    public Result<MockPaperDetailVO> unpublish(@PathVariable Integer id) {
        return Result.success(adminService.unpublish(id));
    }

    /** 删除：有模考记录的试卷需要 force=true 才会连同成绩一起删除 */
    @DeleteMapping("/{id}")
    public Result<Boolean> delete(@PathVariable Integer id,
                                  @RequestParam(defaultValue = "false") boolean force) {
        return Result.success(adminService.delete(id, force));
    }
}
